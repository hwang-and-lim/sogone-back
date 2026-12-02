package org.example.sogone.user.controller;

import java.util.List;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.dto.GenreSummary;
import org.example.sogone.rating.dto.UserRatingSort;
import org.example.sogone.rating.dto.UserRatingsPage;
import org.example.sogone.rating.repository.RatingTarget;
import org.example.sogone.rating.service.UserRatingService;
import org.example.sogone.user.dto.FavoriteTrackItem;
import org.example.sogone.user.service.FavoriteService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/** 인생곡·즐겨찾는 장르·남의 평가 목록 */
@RestController
@RequiredArgsConstructor
public class FavoriteController {
	private final FavoriteService favoriteService;
	private final UserRatingService userRatingService;
	private final org.example.sogone.user.service.UserRelationService userRelationService;

	// 공개: 인생곡 최대 10곡, position 순
	@GetMapping("/api/users/{userId}/favorite-tracks")
	public ResponseEntity<ApiResponse<List<FavoriteTrackItem>>> getFavoriteTracks(
		@PathVariable Long userId, @AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(favoriteService.getFavoriteTracks(userId, viewerId)));
	}

	@PutMapping("/api/me/favorite-tracks")
	public ResponseEntity<ApiResponse<List<FavoriteTrackItem>>> replaceFavoriteTracks(
		@RequestBody AppleIdsRequest request, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(favoriteService.replaceFavoriteTracks(userId,
			request.appleIds() == null ? List.of() : request.appleIds())));
	}

	@GetMapping("/api/me/favorite-genres")
	public ResponseEntity<ApiResponse<List<GenreSummary>>> getFavoriteGenres(@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(favoriteService.getFavoriteGenres(userId)));
	}

	@PutMapping("/api/me/favorite-genres")
	public ResponseEntity<ApiResponse<List<GenreSummary>>> replaceFavoriteGenres(
		@RequestBody GenreIdsRequest request, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(favoriteService.replaceFavoriteGenres(userId, request.genreIds())));
	}

	/**
	 * 남의 평가 목록 (공개, API 문서 4-3): 나만 보기·가려진 리뷰는 글만 null, 별점은 보여 준다.
	 * reviewOnly=true면 리뷰가 보이는 것만
	 */
	@GetMapping("/api/users/{userId}/ratings")
	public ResponseEntity<ApiResponse<UserRatingsPage>> getUserRatings(
		@PathVariable Long userId,
		@RequestParam(defaultValue = "TRACK") RatingTarget type,
		@RequestParam(defaultValue = "LATEST") UserRatingSort sort,
		@RequestParam(defaultValue = "false") boolean reviewOnly,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long viewerId) {
		userRelationService.getProfile(userId, viewerId);   // 탈퇴·나를 차단한 사용자는 404
		return ResponseEntity.ok(ApiResponse.ok(
			userRatingService.getRatings(type, userId, viewerId, null, sort, page, size, reviewOnly)));
	}

	public record AppleIdsRequest(List<String> appleIds) {
	}

	public record GenreIdsRequest(List<Long> genreIds) {
	}
}
