package org.example.sogone.onboarding.controller;

import java.util.List;
import java.util.Map;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.onboarding.dto.OnboardingArtistGroup;
import org.example.sogone.onboarding.dto.OnboardingCompleteRequest;
import org.example.sogone.onboarding.dto.OnboardingTracksResponse;
import org.example.sogone.onboarding.service.OnboardingArtistSeeder;
import org.example.sogone.onboarding.service.OnboardingService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 온보딩 (로그인 필요) + 온보딩 아티스트 시드 (운영자) */
@RestController
@RequiredArgsConstructor
public class OnboardingController {
	private final OnboardingService onboardingService;
	private final OnboardingArtistSeeder onboardingArtistSeeder;

	// GET /api/onboarding/artists?genreIds=1,4,7
	@GetMapping("/api/onboarding/artists")
	public ResponseEntity<ApiResponse<List<OnboardingArtistGroup>>> getArtists(@RequestParam List<Long> genreIds) {
		return ResponseEntity.ok(ApiResponse.ok(onboardingService.getArtists(genreIds)));
	}

	// GET /api/onboarding/tracks?artistAppleIds=1440857781,159260351
	@GetMapping("/api/onboarding/tracks")
	public ResponseEntity<ApiResponse<OnboardingTracksResponse>> getTracks(@RequestParam List<String> artistAppleIds) {
		return ResponseEntity.ok(ApiResponse.ok(onboardingService.getTracks(artistAppleIds)));
	}

	@PostMapping("/api/onboarding/complete")
	public ResponseEntity<ApiResponse<Map<String, Boolean>>> complete(
		@RequestBody @Valid OnboardingCompleteRequest request,
		@AuthenticationPrincipal Long userId
	) {
		onboardingService.complete(userId, request);
		return ResponseEntity.ok(ApiResponse.ok(Map.of("onboarded", true)));
	}

	/** 운영자: seed/onboarding-artists.json으로 온보딩 아티스트 채우기 (아티스트가 없는 장르만) */
	@PostMapping("/api/admin/onboarding-artists/seed")
	public ResponseEntity<ApiResponse<Map<String, Integer>>> seed() {
		return ResponseEntity.ok(ApiResponse.ok(onboardingArtistSeeder.seed()));
	}
}
