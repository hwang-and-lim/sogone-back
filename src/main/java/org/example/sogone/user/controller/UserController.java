package org.example.sogone.user.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.user.dto.FollowUserItem;
import org.example.sogone.user.dto.UserProfileResponse;
import org.example.sogone.user.service.UserRelationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/** 사용자 프로필·팔로우 (조회는 공개, 팔로우는 로그인) */
@RestController
@RequestMapping("/api/users/{userId}")
@RequiredArgsConstructor
public class UserController {
	private final UserRelationService userRelationService;

	@GetMapping
	public ResponseEntity<ApiResponse<UserProfileResponse>> getProfile(
		@PathVariable Long userId, @AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(userRelationService.getProfile(userId, viewerId)));
	}

	@GetMapping("/followers")
	public ResponseEntity<ApiResponse<PageResponse<FollowUserItem>>> getFollowers(
		@PathVariable Long userId,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(userRelationService.getFollowUsers(userId, true, viewerId, page, size)));
	}

	@GetMapping("/following")
	public ResponseEntity<ApiResponse<PageResponse<FollowUserItem>>> getFollowing(
		@PathVariable Long userId,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(userRelationService.getFollowUsers(userId, false, viewerId, page, size)));
	}

	@PutMapping("/follow")
	public ResponseEntity<Void> follow(@PathVariable Long userId, @AuthenticationPrincipal Long me) {
		userRelationService.follow(me, userId);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/block")
	public ResponseEntity<Void> block(@PathVariable Long userId, @AuthenticationPrincipal Long me) {
		userRelationService.block(me, userId);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/block")
	public ResponseEntity<Void> unblock(@PathVariable Long userId, @AuthenticationPrincipal Long me) {
		userRelationService.unblock(me, userId);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/follow")
	public ResponseEntity<Void> unfollow(@PathVariable Long userId, @AuthenticationPrincipal Long me) {
		userRelationService.unfollow(me, userId);
		return ResponseEntity.noContent().build();
	}
}
