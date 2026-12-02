package org.example.sogone.music.service;

import java.util.Optional;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.music.dto.ArtistResponse;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class ArtistService {
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;
	private final ArtistQueryService artistQueryService;

	public ArtistResponse getArtist(String appleId) {
		if (appleId == null || appleId.isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		Optional<CatalogLookup<ArtistResponse>> stored = artistQueryService.findByAppleId(appleId);
		if (stored.isPresent() && stored.get().complete()) {
			return stored.get().response();
		}

		try {
			return fetchAndSave(appleId);
		} catch (BusinessException e) {
			// Apple 장애·한도 초과·서킷 열림: DB에 일부라도 있으면 그 정보로 응답, 없으면 503 그대로
			if (e.getErrorCode() == ErrorCode.EXTERNAL_API_UNAVAILABLE && stored.isPresent()) {
				log.warn("Apple 호출 실패 → DB 정보로 partial 응답 (Artist {})", appleId);
				return stored.get().response().asPartial();
			}
			throw e;
		}
	}

	private ArtistResponse fetchAndSave(String appleId) {
		CatalogArtistDetail catalog = appleMusicClient.getArtist(appleId)
			.orElseThrow(() -> new BusinessException(ErrorCode.ARTIST_NOT_FOUND));

		catalogUpsertService.artistUpsert(catalog);

		return artistQueryService.findByAppleId(catalog.artist().appleId())
			.map(CatalogLookup::response)
			.orElseThrow(() -> new BusinessException(ErrorCode.ARTIST_NOT_FOUND));
	}
}
