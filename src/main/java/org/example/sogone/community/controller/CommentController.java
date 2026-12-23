package org.example.sogone.community.controller;

import org.example.sogone.community.dto.CommentCreateRequest;
import org.example.sogone.community.dto.CommentItem;
import org.example.sogone.community.dto.CommentSort;
import org.example.sogone.community.service.CommentService;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.rating.dto.LikeResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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

/** 댓글 (목록은 공개, 쓰기·삭제·좋아요는 로그인) */
@Tag(name = "12. 커뮤니티")
@RestController
@RequiredArgsConstructor
public class CommentController {
	private final CommentService commentService;

	@Operation(summary = "댓글 목록")
	@GetMapping("/api/posts/{postId}/comments")
	public ResponseEntity<ApiResponse<PageResponse<CommentItem>>> getComments(
		@PathVariable Long postId,
		@RequestParam(defaultValue = "OLDEST") CommentSort sort,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(commentService.getComments(postId, sort, viewerId, page, size)));
	}

	@Operation(summary = "댓글 쓰기")
	@PostMapping("/api/posts/{postId}/comments")
	public ResponseEntity<ApiResponse<CommentItem>> create(
		@PathVariable Long postId, @Valid @RequestBody CommentCreateRequest request, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(commentService.create(userId, postId, request)));
	}

	@Operation(summary = "댓글 삭제")
	@DeleteMapping("/api/comments/{commentId}")
	public ResponseEntity<Void> delete(@PathVariable Long commentId, @AuthenticationPrincipal Long userId) {
		commentService.delete(userId, commentId);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "댓글 좋아요")
	@PutMapping("/api/comments/{commentId}/like")
	public ResponseEntity<ApiResponse<LikeResponse>> like(@PathVariable Long commentId, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(commentService.like(userId, commentId)));
	}

	@Operation(summary = "댓글 좋아요 취소")
	@DeleteMapping("/api/comments/{commentId}/like")
	public ResponseEntity<ApiResponse<LikeResponse>> unlike(@PathVariable Long commentId, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(commentService.unlike(userId, commentId)));
	}
}
