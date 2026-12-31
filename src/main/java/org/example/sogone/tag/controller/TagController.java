package org.example.sogone.tag.controller;

import java.util.List;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.tag.dto.TagChip;
import org.example.sogone.tag.dto.TagTrackItem;
import org.example.sogone.tag.service.TagQueryService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 태그 추천 칩·자동완성·태그 하나 (로그인), 태그의 곡 (공개) */
@Tag(name = "7. 태그")
@RestController
@RequiredArgsConstructor
public class TagController {
	private final TagQueryService tagQueryService;

	@Operation(summary = "리뷰 쓰기 추천 칩")
	@GetMapping("/api/tags/suggestions")
	public ResponseEntity<ApiResponse<List<TagChip>>> suggestions(
		@RequestParam(required = false) String trackAppleId, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(tagQueryService.suggestions(userId, trackAppleId)));
	}

	@Operation(summary = "태그 자동완성")
	@GetMapping("/api/tags/autocomplete")
	public ResponseEntity<ApiResponse<List<TagChip>>> autocomplete(@RequestParam String q) {
		return ResponseEntity.ok(ApiResponse.ok(tagQueryService.autocomplete(q)));
	}

	@Operation(summary = "태그 하나")
	@GetMapping("/api/tags/{tagId}")
	public ResponseEntity<ApiResponse<TagChip>> tag(@PathVariable Long tagId) {
		return ResponseEntity.ok(ApiResponse.ok(tagQueryService.getTag(tagId)));
	}

	@Operation(summary = "태그의 곡")
	@GetMapping("/api/tags/{tagId}/tracks")
	public ResponseEntity<ApiResponse<PageResponse<TagTrackItem>>> tagTracks(
		@PathVariable Long tagId,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
		return ResponseEntity.ok(ApiResponse.ok(tagQueryService.tagTracks(tagId, page, size)));
	}
}
