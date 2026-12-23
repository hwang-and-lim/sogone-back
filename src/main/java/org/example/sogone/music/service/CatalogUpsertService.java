package org.example.sogone.music.service;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogAlbumDetail;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.repository.CatalogUpsertRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * Apple 데이터를 카탈로그 테이블에 저장한다.
 * - public 메서드: "무엇을 어떤 순서로 저장하는지"만 담당 (곡 단위 / 앨범 단위)
 * - private 메서드: 두 흐름이 같이 쓰는 저장 규칙 (장르 매핑, 아티스트·앨범·곡 한 건 저장)
 * 각 public 메서드는 한 트랜잭션 → 중간 실패 시 전부 롤백
 */
@Service
@RequiredArgsConstructor
public class CatalogUpsertService {
	private static final String FALLBACK_GENRE_SLUG = "etc";   // V2 시드의 '기타'
	private static final String SIMILAR_SOURCE_APPLE = "APPLE";

	private final CatalogUpsertRepository catalogUpsertRepository;

	/* ======================= 곡 단위 저장 (곡 상세 조회) ======================= */

	/**
	 * 곡 하나 + 그 곡의 앨범·아티스트·장르 저장.
	 * @return 곡 DB id
	 */
	@Transactional
	public Long trackUpsert(CatalogTrack track) {
		CatalogAlbum album = track.album();
		// tracks.album_id NOT NULL → 앨범 없이는 곡 저장 불가
		if (album == null) {
			throw new BusinessException(ErrorCode.TRACK_NOT_FOUND);
		}

		// 아티스트 대표 장르는 이 곡의 대표 장르로 (곡 응답만으로는 아티스트 장르를 알 수 없음)
		Long trackPrimaryGenreId = mapGenres(track.genreNames()).getFirst();
		List<Long> artistIds = upsertArtists(track.artists(), track.artistName(), trackPrimaryGenreId);

		Long albumId = upsertAlbumRow(album, track.artistName());
		// 앨범 아티스트를 모르니 곡 아티스트로 "추가만" 한다.
		// 앨범 상세로 정확한 값이 이미 들어가 있으면 DO NOTHING이라 덮어쓰지 않음
		catalogUpsertRepository.insertAlbumArtists(albumId, artistIds);

		Long trackId = upsertTrackRow(track, albumId);
		catalogUpsertRepository.insertTrackArtists(trackId, artistIds);
		return trackId;
	}

	/* ======================= 앨범 단위 저장 (앨범 상세 조회) ======================= */

	/**
	 * 앨범 + 앨범 아티스트 + 수록곡(곡·장르) 저장.
	 * A안: 수록곡의 track_artists는 저장하지 않는다 (include가 한 단계라 곡별 아티스트를 모름).
	 *      아티스트가 빈 곡은 곡 상세 조회 때 TrackService가 Apple에서 다시 가져와 채운다
	 * @return 앨범 DB id
	 */
	@Transactional
	public Long albumUpsert(CatalogAlbumDetail detail) {
		CatalogAlbum album = detail.album();
		if (album == null) {
			throw new BusinessException(ErrorCode.ALBUM_NOT_FOUND);
		}

		// ① 앨범 저장 (대표 장르 매핑 포함)
		Long albumId = upsertAlbumRow(album, album.artistName());

		// ② 앨범 아티스트: 이 앨범의 대표 장르를 아티스트 대표 장르로 사용 (처음 저장될 때만 반영됨)
		Long albumPrimaryGenreId = mapGenres(album.genreNames()).getFirst();
		List<Long> artistIds = upsertArtists(detail.artists(), album.artistName(), albumPrimaryGenreId);

		// ③ 앨범-아티스트 "교체": 곡 upsert가 넣어 둔 근사값(피처링 포함)을 정확한 값으로 바꾼다
		//    같은 트랜잭션이라 DELETE~INSERT 사이의 빈 상태는 다른 요청에 보이지 않는다
		catalogUpsertRepository.deleteAlbumArtists(albumId);
		catalogUpsertRepository.insertAlbumArtists(albumId, artistIds);

		// ④ 수록곡: 곡 + 곡 장르만 저장 (track_artists는 비워 둠 → 곡 상세에서 보충)
		for (CatalogTrack track : detail.tracks()) {
			upsertTrackRow(track, albumId);
		}

		// ⑤ 완전한 앨범으로 표시 → 이후 앨범 상세 조회는 DB에서 응답
		catalogUpsertRepository.markAlbumDetailSynced(albumId);
		return albumId;
	}

	/* ======================= 아티스트 단위 저장 (아티스트 상세 조회) ======================= */

	/**
	 * 아티스트(이미지·장르 포함) + 정규 앨범 첫 페이지 + 비슷한 아티스트 저장.
	 * - 앨범의 수록곡은 이 응답에 없으므로 저장하지 않는다 (앨범 상세 조회 때 채워짐)
	 * - album_artists는 "추가만": 아티스트 응답은 앨범의 전체 아티스트를 모르기 때문
	 * @return 아티스트 DB id
	 */
	@Transactional
	public Long artistUpsert(CatalogArtistDetail detail) {
		CatalogArtist artist = detail.artist();
		// 상세 조회인데 id·이름이 없다면 저장할 수 없는 응답 → 404로 처리
		if (artist == null || artist.appleId() == null || artist.name() == null) {
			throw new BusinessException(ErrorCode.ARTIST_NOT_FOUND);
		}

		// ① 아티스트 대표 장르: 아티스트 응답의 장르가 가장 정확 (매핑 없으면 '기타')
		Long genreId = mapGenres(detail.genreNames()).getFirst();

		// ② 아티스트 upsert: 이름·이미지·URL 갱신 (COALESCE라 이미지가 null이면 기존 값 유지)
		Long artistId = catalogUpsertRepository.upsertArtist(artist, artist.name(), genreId);

		// ③ 대표 장르는 upsert에서 갱신되지 않으므로 상세 저장 때만 따로 갱신
		catalogUpsertRepository.updateArtistPrimaryGenre(artistId, genreId);

		// ④ 앨범들: 앨범 행 upsert + 이 아티스트와의 연결 "추가"
		for (CatalogAlbum album : detail.albums()) {
			Long albumId = upsertAlbumRow(album, artist.name());   // 앨범 장르 매핑 포함
			catalogUpsertRepository.insertAlbumArtistIfAbsent(albumId, artistId);
		}

		// ⑤ 비슷한 아티스트: 아티스트로 저장한 뒤 similar_artists(source = APPLE)에 연결 (추천에서 재사용)
		//    이름 없는 항목은 대신 쓸 이름이 없어 건너뛴다
		List<CatalogArtist> similar = detail.similarArtists() == null ? List.of()
			: detail.similarArtists().stream().filter(a -> a.name() != null).toList();
		List<Long> similarIds = upsertArtists(similar, null, genreId);
		catalogUpsertRepository.upsertSimilarArtists(SIMILAR_SOURCE_APPLE, artistId, similarIds);

		// ⑥ 상세 동기화 완료 표시 (인기곡은 앨범 정보가 없어 저장하지 않고 응답에만 쓴다)
		catalogUpsertRepository.markArtistDetailSynced(artistId);
		return artistId;
	}

	/* ======================= 공통 저장 규칙 ======================= */

	/**
	 * 아티스트 목록 upsert → DB id 목록 (입력 순서 유지 = position).
	 * @param fallbackName 아티스트 이름이 없을 때 쓸 이름 (artists.name NOT NULL)
	 * @param genreId      처음 저장되는 아티스트의 대표 장르
	 */
	private List<Long> upsertArtists(List<CatalogArtist> artists, String fallbackName, Long genreId) {
		if (artists == null) {
			return List.of();
		}
		return artists.stream()
			.filter(a -> a.appleId() != null)                        // id 없으면 저장 불가
			.map(a -> catalogUpsertRepository.upsertArtist(
				a, Objects.requireNonNullElse(a.name(), fallbackName), genreId))
			.distinct()                                              // 같은 아티스트 중복 → 연결 PK 충돌 방지
			.toList();
	}

	/**
	 * 앨범 한 건 upsert (대표 장르 매핑 포함) → 앨범 DB id.
	 * @param fallbackArtistName album.artistName()이 없을 때 쓸 표시 이름 (NOT NULL 컬럼)
	 */
	private Long upsertAlbumRow(CatalogAlbum album, String fallbackArtistName) {
		Long albumGenreId = mapGenres(album.genreNames()).getFirst();
		String displayName = Objects.requireNonNullElse(album.artistName(), fallbackArtistName);
		return catalogUpsertRepository.upsertAlbum(album, displayName, albumGenreId);
	}

	/**
	 * 곡 한 건 upsert + 곡 장르 연결 → 곡 DB id.
	 * track.album()은 보지 않고 albumId를 받는다 (앨범 수록곡은 album 필드가 비어 있으므로)
	 */
	private Long upsertTrackRow(CatalogTrack track, Long albumId) {
		Long trackId = catalogUpsertRepository.upsertTrack(track, albumId, toInteger(track.durationMs()));
		catalogUpsertRepository.insertTrackGenres(trackId, mapGenres(track.genreNames()));
		return trackId;
	}

	/**
	 * Apple 장르 이름 목록 → 소곤 장르 id 목록 (Apple 순서 유지, 중복 제거).
	 * 하나도 매핑 안 되면 ['기타'] → 항상 비어 있지 않으므로 getFirst()가 안전
	 */
	private List<Long> mapGenres(List<String> appleGenreNames) {
		List<String> names = appleGenreNames == null ? List.of() : appleGenreNames;
		Map<String, Long> mapped = catalogUpsertRepository.findGenreIdsByAppleNames(names);

		List<Long> ids = names.stream()
			.map(mapped::get)
			.filter(Objects::nonNull)
			.distinct()
			.toList();

		return ids.isEmpty()
			? List.of(catalogUpsertRepository.findGenreIdBySlug(FALLBACK_GENRE_SLUG))
			: ids;
	}

	// CatalogTrack은 Long, DB는 INT. null 유지, 범위 초과 시 예외
	private Integer toInteger(Long value) {
		return value == null ? null : Math.toIntExact(value);
	}
}