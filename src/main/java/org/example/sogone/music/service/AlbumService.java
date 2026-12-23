package org.example.sogone.music.service;

import java.util.Optional;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbumDetail;
import org.example.sogone.music.dto.AlbumResponse;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class AlbumService {
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;
	private final AlbumQueryService albumQueryService;

	/**
	 * @param userId 로그인 사용자 (비로그인이면 null)
	 */
	public AlbumResponse getAlbum(String appleId, Long userId) {
		if (appleId == null || appleId.isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		Optional<CatalogLookup<AlbumResponse>> stored = albumQueryService.findByAppleId(appleId, userId);
		if (stored.isPresent() && stored.get().complete()) {
			return stored.get().response();
		}

		try {
			return fetchAndSave(appleId, userId);
		} catch (BusinessException e) {
			// Apple 장애·한도 초과·서킷 열림: DB에 일부라도 있으면 그 정보로 응답, 없으면 503 그대로
			if (e.getErrorCode() == ErrorCode.EXTERNAL_API_UNAVAILABLE && stored.isPresent()) {
				log.warn("Apple 호출 실패 → DB 정보로 partial 응답 (Album {})", appleId);
				return stored.get().response().asPartial();
			}
			throw e;
		}
	}

	private AlbumResponse fetchAndSave(String appleId, Long userId) {
		CatalogAlbumDetail catalog = appleMusicClient.getAlbum(appleId)
			.orElseThrow(() -> new BusinessException(ErrorCode.ALBUM_NOT_FOUND));

		catalogUpsertService.albumUpsert(catalog);

		return albumQueryService.findByAppleId(catalog.album().appleId(), userId)
			.map(CatalogLookup::response)
			.orElseThrow(() -> new BusinessException(ErrorCode.ALBUM_NOT_FOUND));
	}
}
