package org.example.sogone.community.controller;

import org.example.sogone.community.dto.PostCard;
import org.example.sogone.community.dto.PostCreateRequest;
import org.example.sogone.community.dto.PostDetail;
import org.example.sogone.community.dto.PostPeriod;
import org.example.sogone.community.dto.PostSort;
import org.example.sogone.community.dto.PostType;
import org.example.sogone.community.dto.PostUpdateRequest;
import org.example.sogone.community.service.PostListService;
import org.example.sogone.community.service.PostService;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.rating.dto.LikeResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 커뮤니티 글 (조회는 공개, 쓰기·수정·삭제는 로그인) */
@Tag(name = "12. 커뮤니티")
@RestController
@RequiredArgsConstructor
public class PostController {
	private final PostService postService;
	private final PostListService postListService;

	/** 글 목록 (API 문서 12-1) */
	@Operation(summary = "글 목록")
	@GetMapping("/api/posts")
	public ResponseEntity<ApiResponse<PageResponse<PostCard>>> getPosts(
		@RequestParam(required = false) PostType type,
		@RequestParam(required = false) String genre,
		@RequestParam(defaultValue = "HOT") PostSort sort,
		@RequestParam(defaultValue = "WEEK") PostPeriod period,
		@RequestParam(required = false) String tag,
		@RequestParam(required = false) Integer decade,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(
			postListService.getPosts(type, genre, sort, period, tag, decade, viewerId, page, size)));
	}

	@Operation(summary = "글 좋아요")
	@PutMapping("/api/posts/{postId}/like")
	public ResponseEntity<ApiResponse<LikeResponse>> like(@PathVariable Long postId, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(postListService.like(userId, postId)));
	}

	@Operation(summary = "글 좋아요 취소")
	@DeleteMapping("/api/posts/{postId}/like")
	public ResponseEntity<ApiResponse<LikeResponse>> unlike(@PathVariable Long postId, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(postListService.unlike(userId, postId)));
	}

	@Operation(summary = "글쓰기")
	@PostMapping("/api/posts")
	public ResponseEntity<ApiResponse<PostDetail>> create(
		@Valid @RequestBody PostCreateRequest request, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(postService.create(userId, request)));
	}

	@Operation(summary = "글 상세")
	@GetMapping("/api/posts/{postId}")
	public ResponseEntity<ApiResponse<PostDetail>> getDetail(
		@PathVariable Long postId, @AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(postService.getDetail(postId, viewerId)));
	}

	@Operation(summary = "글 수정")
	@PatchMapping("/api/posts/{postId}")
	public ResponseEntity<ApiResponse<PostDetail>> update(
		@PathVariable Long postId, @Valid @RequestBody PostUpdateRequest request, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(postService.update(userId, postId, request)));
	}

	@Operation(summary = "글 삭제")
	@DeleteMapping("/api/posts/{postId}")
	public ResponseEntity<Void> delete(@PathVariable Long postId, @AuthenticationPrincipal Long userId) {
		postService.delete(userId, postId);
		return ResponseEntity.noContent().build();
	}

	/** 이 곡이 추천된 글 (API 문서 5-5) */
	@Operation(summary = "이 곡이 첨부된 글")
	@GetMapping("/api/tracks/{appleId}/posts")
	public ResponseEntity<ApiResponse<PageResponse<PostCard>>> getTrackPosts(
		@PathVariable String appleId,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(postService.getTrackPosts(appleId, viewerId, page, size)));
	}

	/** 사용자가 쓴 글 (API 문서 4-4) */
	@Operation(summary = "사용자의 글")
	@GetMapping("/api/users/{userId}/posts")
	public ResponseEntity<ApiResponse<PageResponse<PostCard>>> getUserPosts(
		@PathVariable Long userId,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(postService.getUserPosts(userId, viewerId, page, size)));
	}
}
