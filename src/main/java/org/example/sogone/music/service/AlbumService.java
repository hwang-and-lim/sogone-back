package org.example.sogone.music.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbumDetail;
import org.example.sogone.music.dto.AlbumResponse;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AlbumService {
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;
	private final AlbumQueryService albumQueryService;

	public AlbumResponse getAlbum(String appleId) {
		if (appleId == null || appleId.isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		return albumQueryService.findByAppleId(appleId)
			.orElseGet(() -> fetchAndSave(appleId));
	}

	private AlbumResponse fetchAndSave(String appleId) {
		CatalogAlbumDetail catalog = appleMusicClient.getAlbum(appleId)
			.orElseThrow(() -> new BusinessException(ErrorCode.ALBUM_NOT_FOUND));

		catalogUpsertService.albumUpsert(catalog);

		return albumQueryService.findByAppleId(catalog.album().appleId())
			.orElseThrow(() -> new BusinessException(ErrorCode.ALBUM_NOT_FOUND));
	}
}
