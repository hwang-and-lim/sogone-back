package org.example.sogone.admin.onboarding;

import org.example.sogone.admin.onboarding.OnboardingArtistDtos.OnboardingArtists;
import org.example.sogone.admin.onboarding.OnboardingArtistDtos.UpdateRequest;
import org.example.sogone.global.common.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 운영자 온보딩 아티스트 (ADMIN 전용) */
@RestController
@RequiredArgsConstructor
public class AdminOnboardingArtistController {
	private final AdminOnboardingArtistService service;

	@GetMapping("/api/admin/onboarding-artists")
	public ResponseEntity<ApiResponse<OnboardingArtists>> get(@RequestParam Long genreId) {
		return ResponseEntity.ok(ApiResponse.ok(service.get(genreId)));
	}

	@PutMapping("/api/admin/onboarding-artists/{genreId}")
	public ResponseEntity<ApiResponse<OnboardingArtists>> update(@AuthenticationPrincipal Long adminId,
		@PathVariable Long genreId, @Valid @RequestBody UpdateRequest request) {
		return ResponseEntity.ok(ApiResponse.ok(service.update(adminId, genreId, request.artists())));
	}
}
