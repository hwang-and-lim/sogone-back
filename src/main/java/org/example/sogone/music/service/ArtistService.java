package org.example.sogone.music.service;

import java.util.Optional;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbumPage;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.music.dto.AlbumsCursor;
import org.example.sogone.music.dto.ArtistAlbumsPage;
import org.example.sogone.music.dto.ArtistResponse;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 아티스트 상세 흐름.
 * 인기곡·앨범·비슷한 아티스트는 DB에 다 담기지 않으므로(인기곡은 앨범 정보가 없음) 항상 Apple 뷰를 쓰고,
 * Apple 응답은 Redis에 12시간 캐시된다. DB 저장(upsert)은 상세 동기화 전 아티스트일 때만 한다.
 * Apple 장애면 DB 정보로 partial 응답, DB에도 없으면 503
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArtistService {
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;
	private final ArtistQueryService artistQueryService;

	/**
	 * @param userId 로그인 사용자 (비로그인이면 null)
	 */
	public ArtistResponse getArtist(String appleId, Long userId) {
		if (appleId == null || appleId.isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		Optional<Boolean> stored = artistQueryService.findSyncState(appleId);
		try {
			CatalogArtistDetail detail = appleMusicClient.getArtist(appleId)
				.orElseThrow(() -> new BusinessException(ErrorCode.ARTIST_NOT_FOUND));

			// Apple이 다른 id로 돌려줄 수 있어 응답의 id 기준으로 저장·조회
			String savedAppleId = detail.artist().appleId();
			if (!artistQueryService.findSyncState(savedAppleId).orElse(false)) {
				catalogUpsertService.artistUpsert(detail);
			}

			return artistQueryService.build(savedAppleId, userId, detail)
				.orElseThrow(() -> new BusinessException(ErrorCode.ARTIST_NOT_FOUND));
		} catch (BusinessException e) {
			// Apple 장애·한도 초과·서킷 열림: DB에 있으면 그 정보로 응답, 없으면 503 그대로
			if (e.getErrorCode() == ErrorCode.EXTERNAL_API_UNAVAILABLE && stored.isPresent()) {
				log.warn("Apple 호출 실패 → DB 정보로 partial 응답 (Artist {})", appleId);
				return artistQueryService.build(appleId, userId, null)
					.map(ArtistResponse::asPartial)
					.orElseThrow(() -> e);
			}
			throw e;
		}
	}

	/**
	 * 디스코그래피 더보기. cursor가 없으면 첫 페이지.
	 * Apple 장애면 503 (다음 페이지 정보는 DB에 없음)
	 */
	public ArtistAlbumsPage getArtistAlbums(String appleId, String cursor) {
		if (appleId == null || appleId.isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		int offset = AlbumsCursor.decode(cursor);
		CatalogAlbumPage page = appleMusicClient.getArtistAlbums(appleId, offset);

		return new ArtistAlbumsPage(
			artistQueryService.toAlbumItems(page.albums()),
			AlbumsCursor.encode(page.nextOffset()));
	}
}
