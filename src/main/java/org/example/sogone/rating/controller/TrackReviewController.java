package org.example.sogone.rating.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.rating.dto.LikeResponse;
import org.example.sogone.rating.dto.RatingResponse;
import org.example.sogone.rating.dto.ReviewItem;
import org.example.sogone.rating.dto.ReviewRequest;
import org.example.sogone.rating.dto.ReviewSort;
import org.example.sogone.rating.repository.RatingTarget;
import org.example.sogone.rating.service.ReviewService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 곡 리뷰·리뷰 좋아요 */
@Tag(name = "6. 평가·리뷰")
@RestController
@RequiredArgsConstructor
public class TrackReviewController {
	private final ReviewService reviewService;

	@Operation(summary = "곡 리뷰 쓰기·고치기")
	@PutMapping("/api/tracks/{appleId}/rating/review")
	public ResponseEntity<ApiResponse<RatingResponse>> writeReview(
		@PathVariable String appleId,
		@RequestBody @Valid ReviewRequest request,
		@AuthenticationPrincipal Long userId
	) {
		return ResponseEntity.ok(ApiResponse.ok(reviewService.writeReview(RatingTarget.TRACK, userId, appleId, request)));
	}

	@Operation(summary = "곡 리뷰만 삭제 (별점은 남음)")
	@DeleteMapping("/api/tracks/{appleId}/rating/review")
	public ResponseEntity<Void> deleteReview(@PathVariable String appleId, @AuthenticationPrincipal Long userId) {
		reviewService.deleteReview(RatingTarget.TRACK, userId, appleId);
		return ResponseEntity.noContent().build();
	}

	// 공개: GET /api/tracks/{appleId}/reviews?sort=POPULAR&page=0
	@Operation(summary = "곡 리뷰 목록")
	@GetMapping("/api/tracks/{appleId}/reviews")
	public ResponseEntity<ApiResponse<PageResponse<ReviewItem>>> getReviews(
		@PathVariable String appleId,
		@RequestParam(defaultValue = "POPULAR") ReviewSort sort,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long userId
	) {
		return ResponseEntity.ok(ApiResponse.ok(
			reviewService.getReviews(RatingTarget.TRACK, appleId, sort, page, size, userId)));
	}

	@Operation(summary = "곡 리뷰 좋아요")
	@PutMapping("/api/track-ratings/{ratingId}/like")
	public ResponseEntity<ApiResponse<LikeResponse>> like(@PathVariable Long ratingId, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(reviewService.like(RatingTarget.TRACK, userId, ratingId)));
	}

	@Operation(summary = "곡 리뷰 좋아요 취소")
	@DeleteMapping("/api/track-ratings/{ratingId}/like")
	public ResponseEntity<ApiResponse<LikeResponse>> unlike(@PathVariable Long ratingId, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(reviewService.unlike(RatingTarget.TRACK, userId, ratingId)));
	}
}
