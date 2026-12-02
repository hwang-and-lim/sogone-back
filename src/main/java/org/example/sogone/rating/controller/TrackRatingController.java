package org.example.sogone.rating.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.rating.dto.RatingRequest;
import org.example.sogone.rating.dto.RatingResponse;
import org.example.sogone.rating.service.TrackRatingService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 곡 별점 (로그인 필요) */
@RestController
@RequestMapping("/api/tracks/{appleId}/rating")
@RequiredArgsConstructor
public class TrackRatingController {
	private final TrackRatingService trackRatingService;

	@PutMapping
	public ResponseEntity<ApiResponse<RatingResponse>> rate(
		@PathVariable String appleId,
		@RequestBody @Valid RatingRequest request,
		@AuthenticationPrincipal Long userId
	) {
		return ResponseEntity.ok(ApiResponse.ok(trackRatingService.rate(userId, appleId, request)));
	}

	@DeleteMapping
	public ResponseEntity<Void> delete(
		@PathVariable String appleId,
		@AuthenticationPrincipal Long userId
	) {
		trackRatingService.delete(userId, appleId);
		return ResponseEntity.noContent().build();
	}
}
