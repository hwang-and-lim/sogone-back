package org.example.sogone.music.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.music.dto.ArtistResponse;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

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

		// 상세 동기화 전 아티스트는 QueryService가 empty를 돌려주므로 Apple에서 가져와 채운다
		return artistQueryService.findByAppleId(appleId)
			.orElseGet(() -> fetchAndSave(appleId));
	}

	private ArtistResponse fetchAndSave(String appleId) {
		CatalogArtistDetail catalog = appleMusicClient.getArtist(appleId)
			.orElseThrow(() -> new BusinessException(ErrorCode.ARTIST_NOT_FOUND));

		catalogUpsertService.artistUpsert(catalog);

		return artistQueryService.findByAppleId(catalog.artist().appleId())
			.orElseThrow(() -> new BusinessException(ErrorCode.ARTIST_NOT_FOUND));
	}
}
