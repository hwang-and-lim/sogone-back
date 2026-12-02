package org.example.sogone.onboarding.dto;

import java.util.List;

import org.example.sogone.music.dto.TrackCard;

/**
 * 고른 아티스트의 인기곡 (최대 30곡).
 *
 * @param partial Apple 장애로 일부 아티스트의 곡을 못 받았으면 true
 */
public record OnboardingTracksResponse(
	List<TrackCard.Track> tracks,
	boolean partial
) {
}
