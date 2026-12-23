package org.example.sogone.admin.onboarding;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class OnboardingArtistDtos {
	private OnboardingArtistDtos() {
	}

	public record GenreRef(Long id, String name) {
	}

	/** @param pickRate 이 장르를 고른 사용자 중 온보딩에서 이 아티스트를 고른 비율 (0~1) */
	public record ArtistRow(String appleId, String name, int sortOrder, boolean isActive, double pickRate) {
	}

	public record OnboardingArtists(GenreRef genre, List<ArtistRow> artists) {
	}

	public record ArtistEntry(@NotBlank @Size(max = 32) String appleId, @NotNull Boolean isActive) {
	}

	/** 보낸 순서가 sort_order. 목록을 통째로 바꾼다 */
	public record UpdateRequest(@NotNull @Size(max = 50) List<@Valid @NotNull ArtistEntry> artists) {
	}
}
