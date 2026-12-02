package org.example.sogone.onboarding.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 온보딩 완료 (API 문서 3-3).
 *
 * @param nickname       선택. 소셜 가입자가 임시 닉네임을 바꿀 때
 * @param genreIds       3개 이상, 순서대로 즐겨찾는 장르
 * @param artistAppleIds 1개 이상 → 팔로우 (source = ONBOARDING)
 * @param favoriteTracks 3~10곡, 순서대로 인생곡 position 1~10
 */
public record OnboardingCompleteRequest(
	String nickname,
	@NotNull @Size(min = 3, message = "장르를 3개 이상 골라 주세요") List<Long> genreIds,
	@NotNull @Size(min = 1, message = "아티스트를 1명 이상 골라 주세요") List<String> artistAppleIds,
	@NotNull @Size(min = 3, max = 10, message = "곡을 3~10곡 골라 주세요") List<@Valid FavoriteTrack> favoriteTracks
) {
	public record FavoriteTrack(
		@NotNull String appleId,
		@NotNull FavoriteTrackSource source
	) {
	}

	/** 인생곡을 고른 곳 */
	public enum FavoriteTrackSource {
		ONBOARDING_SUGGEST,   // 추천된 인기곡에서
		ONBOARDING_SEARCH     // 검색해서
	}
}
