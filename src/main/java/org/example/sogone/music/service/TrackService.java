package org.example.sogone.music.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.dto.TrackResponse;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TrackService {
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;
	private final TrackQueryService trackQueryService;

	public TrackResponse getTrack(String appleId) {
		if (appleId == null || appleId.isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		return trackQueryService.findByAppleId(appleId)
			.filter(response -> !response.artists().isEmpty())
			.orElseGet(() -> fetchAndSave(appleId));
	}

	private TrackResponse fetchAndSave(String appleId) {
		CatalogTrack catalog = appleMusicClient.getTrack(appleId)
			.orElseThrow(() -> new BusinessException(ErrorCode.TRACK_NOT_FOUND));

		catalogUpsertService.trackUpsert(catalog);

		return trackQueryService.findByAppleId(catalog.appleId())
			.orElseThrow(() -> new BusinessException(ErrorCode.TRACK_NOT_FOUND));
	}
}
