package org.example.sogone.tag.controller;

import java.util.List;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.tag.dto.TagSummary;
import org.example.sogone.tag.dto.TrackTagsRequest;
import org.example.sogone.tag.service.TrackTagService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 곡에 태그 달기 (로그인·제한 불가) */
@Tag(name = "7. 태그")
@RestController
@RequiredArgsConstructor
public class TrackTagController {
	private final TrackTagService trackTagService;

	@Operation(summary = "이 곡에 내가 단 태그 통째로 바꾸기")
	@PutMapping("/api/tracks/{appleId}/tags")
	public ResponseEntity<ApiResponse<List<TagSummary>>> replaceMyTags(
		@PathVariable String appleId,
		@RequestBody @Valid TrackTagsRequest request,
		@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(
			trackTagService.replaceMyTags(userId, appleId, request.tags(), request.isPublic())));
	}
}
