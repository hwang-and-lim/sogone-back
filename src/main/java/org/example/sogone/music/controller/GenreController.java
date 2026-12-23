package org.example.sogone.music.controller;

import java.util.List;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.dto.genre.GenreDetailResponse;
import org.example.sogone.music.dto.genre.GenreNode;
import org.example.sogone.music.dto.genre.GenreTrackItem;
import org.example.sogone.music.dto.genre.GenreTrackSort;
import org.example.sogone.music.service.GenreService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 장르 (모두 공개 API) */
@Tag(name = "5. 음악 정보")
@RestController
@RequestMapping("/api/genres")
@RequiredArgsConstructor
public class GenreController {
	private final GenreService genreService;

	@Operation(summary = "장르 트리")
	@GetMapping
	public ResponseEntity<ApiResponse<List<GenreNode>>> getGenres() {
		return ResponseEntity.ok(ApiResponse.ok(genreService.getGenres()));
	}

	@Operation(summary = "장르 상세")
	@GetMapping("/{slug}")
	public ResponseEntity<ApiResponse<GenreDetailResponse>> getGenre(
		@PathVariable String slug,
		@AuthenticationPrincipal Long userId   // 비로그인이면 null → isFavorite false
	) {
		return ResponseEntity.ok(ApiResponse.ok(genreService.getGenre(slug, userId)));
	}

	// GET /api/genres/{slug}/tracks?sort=POPULAR&page=0&size=20
	@Operation(summary = "장르의 곡")
	@GetMapping("/{slug}/tracks")
	public ResponseEntity<ApiResponse<PageResponse<GenreTrackItem>>> getGenreTracks(
		@PathVariable String slug,
		@RequestParam(defaultValue = "POPULAR") GenreTrackSort sort,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size
	) {
		return ResponseEntity.ok(ApiResponse.ok(genreService.getGenreTracks(slug, sort, page, size)));
	}
}
