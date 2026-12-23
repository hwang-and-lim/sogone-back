package org.example.sogone.search.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.search.dto.SearchType;
import org.example.sogone.search.service.SearchService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 검색 (공개 API) */
@Tag(name = "5. 음악 정보")
@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class SearchController {
	private final SearchService searchService;

	/**
	 * GET /api/search?q=온정원&type=ALL&page=0&size=20
	 * - ALL: 종류별 5개 { tracks, albums, artists, users, partial }
	 * - 그 외: 페이지 응답 + partial
	 */
	@Operation(summary = "검색")
	@GetMapping
	public ResponseEntity<ApiResponse<?>> search(
		@RequestParam(required = false) String q,
		@RequestParam(defaultValue = "ALL") SearchType type,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long userId   // 비로그인이면 null
	) {
		if (type == SearchType.ALL) {
			return ResponseEntity.ok(ApiResponse.ok(searchService.searchAll(q, userId)));
		}
		return ResponseEntity.ok(ApiResponse.ok(searchService.searchByType(q, type, page, size, userId)));
	}
}
