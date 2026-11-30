package org.example.sogone.music.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TrackService {
	private final AppleMusicClient appleMusicClient;

	public CatalogTrack getTrack(String appleId) {
		if (appleId == null || appleId.isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		return appleMusicClient.getTrack(appleId).orElseThrow(
			() -> new BusinessException(ErrorCode.TRACK_NOT_FOUND)
		);
	}
}
