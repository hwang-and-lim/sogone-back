package org.example.sogone.rating.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.rating.dto.LikeResponse;
import org.example.sogone.rating.dto.RatingRequest;
import org.example.sogone.rating.dto.RatingResponse;
import org.example.sogone.rating.dto.ReviewItem;
import org.example.sogone.rating.dto.ReviewRequest;
import org.example.sogone.rating.dto.ReviewSort;
import org.example.sogone.rating.repository.RatingTarget;
import org.example.sogone.rating.service.AlbumRatingService;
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

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 앨범 평가·리뷰·리뷰 좋아요 (곡과 같은 모양, 경로만 /api/albums·/api/album-ratings) */
@RestController
@RequiredArgsConstructor
public class AlbumRatingController {
	private final AlbumRatingService albumRatingService;
	private final ReviewService reviewService;

	@PutMapping("/api/albums/{appleId}/rating")
	public ResponseEntity<ApiResponse<RatingResponse>> rate(
		@PathVariable String appleId,
		@RequestBody @Valid RatingRequest request,
		@AuthenticationPrincipal Long userId
	) {
		return ResponseEntity.ok(ApiResponse.ok(albumRatingService.rate(userId, appleId, request)));
	}

	@DeleteMapping("/api/albums/{appleId}/rating")
	public ResponseEntity<Void> delete(@PathVariable String appleId, @AuthenticationPrincipal Long userId) {
		albumRatingService.delete(userId, appleId);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/api/albums/{appleId}/rating/review")
	public ResponseEntity<ApiResponse<RatingResponse>> writeReview(
		@PathVariable String appleId,
		@RequestBody @Valid ReviewRequest request,
		@AuthenticationPrincipal Long userId
	) {
		return ResponseEntity.ok(ApiResponse.ok(reviewService.writeReview(RatingTarget.ALBUM, userId, appleId, request)));
	}

	@DeleteMapping("/api/albums/{appleId}/rating/review")
	public ResponseEntity<Void> deleteReview(@PathVariable String appleId, @AuthenticationPrincipal Long userId) {
		reviewService.deleteReview(RatingTarget.ALBUM, userId, appleId);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/api/albums/{appleId}/reviews")
	public ResponseEntity<ApiResponse<PageResponse<ReviewItem>>> getReviews(
		@PathVariable String appleId,
		@RequestParam(defaultValue = "POPULAR") ReviewSort sort,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long userId
	) {
		return ResponseEntity.ok(ApiResponse.ok(
			reviewService.getReviews(RatingTarget.ALBUM, appleId, sort, page, size, userId)));
	}

	@PutMapping("/api/album-ratings/{ratingId}/like")
	public ResponseEntity<ApiResponse<LikeResponse>> like(@PathVariable Long ratingId, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(reviewService.like(RatingTarget.ALBUM, userId, ratingId)));
	}

	@DeleteMapping("/api/album-ratings/{ratingId}/like")
	public ResponseEntity<ApiResponse<LikeResponse>> unlike(@PathVariable Long ratingId, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(reviewService.unlike(RatingTarget.ALBUM, userId, ratingId)));
	}
}
