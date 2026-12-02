package org.example.sogone.onboarding.dto;

import java.util.List;

import org.example.sogone.music.dto.ArtistCard;
import org.example.sogone.music.dto.GenreSummary;

/** 장르 하나의 온보딩 아티스트 (최대 12명, sort_order 순) */
public record OnboardingArtistGroup(
	GenreSummary genre,
	List<ArtistCard> artists
) {
}
