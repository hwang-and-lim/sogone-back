package org.example.sogone.rating.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.rating.dto.UserRatingSort;
import org.example.sogone.rating.dto.UserRatingsPage;
import org.example.sogone.rating.repository.RatingTarget;
import org.example.sogone.rating.service.UserRatingService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 내 평가 목록 (로그인 필요) */
@Tag(name = "6. 평가·리뷰")
@RestController
@RequiredArgsConstructor
public class MyRatingController {
	private final UserRatingService userRatingService;

	// GET /api/me/ratings?type=TRACK&score=9&sort=LATEST&page=0
	@Operation(summary = "내 평가 목록")
	@GetMapping("/api/me/ratings")
	public ResponseEntity<ApiResponse<UserRatingsPage>> getMyRatings(
		@RequestParam(defaultValue = "TRACK") RatingTarget type,
		@RequestParam(required = false) Integer score,
		@RequestParam(defaultValue = "LATEST") UserRatingSort sort,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long userId
	) {
		return ResponseEntity.ok(ApiResponse.ok(
			userRatingService.getRatings(type, userId, userId, score, sort, page, size)));
	}
}
