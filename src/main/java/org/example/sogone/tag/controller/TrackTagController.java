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

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 곡에 태그 달기 (로그인·제한 불가) */
@RestController
@RequiredArgsConstructor
public class TrackTagController {
	private final TrackTagService trackTagService;

	@PutMapping("/api/tracks/{appleId}/tags")
	public ResponseEntity<ApiResponse<List<TagSummary>>> replaceMyTags(
		@PathVariable String appleId,
		@RequestBody @Valid TrackTagsRequest request,
		@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(trackTagService.replaceMyTags(userId, appleId, request.tags())));
	}
}
