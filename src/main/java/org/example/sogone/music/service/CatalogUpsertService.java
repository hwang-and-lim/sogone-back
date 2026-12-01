package org.example.sogone.music.service;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.repository.CatalogUpsertRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CatalogUpsertService {
	private static final String FALLBACK_GENRE_SLUG = "etc";   // V2 시드의 '기타'

	private final CatalogUpsertRepository catalogUpsertRepository;

	/** @return 저장(또는 갱신)된 곡의 DB id */
	@Transactional
	public Long upsert(CatalogTrack track) {
		CatalogAlbum album = track.album();
		// tracks.album_id가 NOT NULL → 앨범 정보 없이는 곡을 저장할 수 없다
		if (album == null) {
			throw new BusinessException(ErrorCode.TRACK_NOT_FOUND);
		}

		// ① 장르: 곡 장르를 소곤 장르 id 목록으로 (첫 번째 = 대표 장르)
		List<Long> trackGenreIds = mapGenres(track.genreNames());
		Long primaryGenreId = trackGenreIds.getFirst();
		// 앨범 장르가 매핑되면 그걸, 아니면 곡 대표 장르를 앨범 대표 장르로
		Long albumGenreId = mapGenres(album.genreNames()).getFirst();

		// ② 아티스트: 곡의 아티스트들을 순서대로 upsert → DB id 목록
		List<Long> artistIds = track.artists().stream()
			.filter(a -> a.appleId() != null)                     // id 없는 아티스트는 저장 불가
			.map(a -> catalogUpsertRepository.upsertArtist(a, artistName(a, track), primaryGenreId))
			.distinct()                                           // 같은 아티스트 중복 → PK 충돌 방지
			.toList();

		// ③ 앨범
		String albumArtistName = Objects.requireNonNullElse(album.artistName(), track.artistName());
		Long albumId = catalogUpsertRepository.upsertAlbum(album, albumArtistName, albumGenreId);

		// ④ 앨범-아티스트: 곡 조회로는 앨범 아티스트를 알 수 없어 곡 아티스트로 대신 채운다
		catalogUpsertRepository.insertAlbumArtists(albumId, artistIds);

		// ⑤ 곡
		Long trackId = catalogUpsertRepository.upsertTrack(track, albumId, toInteger(track.durationMs()));

		// ⑥ 곡-아티스트, ⑦ 곡-장르
		catalogUpsertRepository.insertTrackArtists(trackId, artistIds);
		catalogUpsertRepository.insertTrackGenres(trackId, trackGenreIds);

		return trackId;
	}

	/**
	 * Apple 장르 이름 목록 → 소곤 장르 id 목록.
	 * - Apple 순서 유지 (Apple은 대표 장르를 앞에 준다)
	 * - 여러 Apple 장르가 같은 소곤 장르로 묶이면 중복 제거 (track_genres PK 충돌 방지)
	 * - 하나도 매핑 안 되면 ['기타'] → 결과가 비지 않으므로 getFirst()가 안전
	 */
	private List<Long> mapGenres(List<String> appleGenreNames) {
		List<String> names = appleGenreNames == null ? List.of() : appleGenreNames;
		Map<String, Long> mapped = catalogUpsertRepository.findGenreIdsByAppleNames(names);

		List<Long> ids = names.stream()
			.map(mapped::get)          // 매핑 없는 이름은 null
			.filter(Objects::nonNull)
			.distinct()
			.toList();

		return ids.isEmpty()
			? List.of(catalogUpsertRepository.findGenreIdBySlug(FALLBACK_GENRE_SLUG))
			: ids;
	}

	// artists.name은 NOT NULL. include로 온 아티스트는 attributes가 없을 수 있어 곡 아티스트명으로 대체
	private String artistName(CatalogArtist artist, CatalogTrack track) {
		return Objects.requireNonNullElse(artist.name(), track.artistName());
	}

	// CatalogTrack은 Long, DB는 INT. null은 그대로, 범위 초과면 예외 (곡 길이로는 사실상 불가능)
	private Integer toInteger(Long value) {
		return value == null ? null : Math.toIntExact(value);
	}
}
