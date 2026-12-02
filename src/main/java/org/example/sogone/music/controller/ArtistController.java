package org.example.sogone.music.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.music.dto.ArtistAlbumsPage;
import org.example.sogone.music.dto.ArtistResponse;
import org.example.sogone.music.service.ArtistService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/artists")
@RequiredArgsConstructor
public class ArtistController {
	private final ArtistService artistService;

	@GetMapping("/{appleId}")
	public ResponseEntity<ApiResponse<ArtistResponse>> getArtist(
		@PathVariable String appleId,
		@AuthenticationPrincipal Long userId   // 공개 API: 비로그인이면 null
	) {
		return ResponseEntity.ok(ApiResponse.ok(artistService.getArtist(appleId, userId)));
	}

	// 디스코그래피 더보기: GET /api/artists/{appleId}/albums?cursor=eyJvZmZzZXQiOjI1fQ
	@GetMapping("/{appleId}/albums")
	public ResponseEntity<ApiResponse<ArtistAlbumsPage>> getArtistAlbums(
		@PathVariable String appleId,
		@RequestParam(required = false) String cursor
	) {
		return ResponseEntity.ok(ApiResponse.ok(artistService.getArtistAlbums(appleId, cursor)));
	}
}
