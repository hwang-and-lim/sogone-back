package org.example.sogone.music.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.music.dto.AlbumResponse;
import org.example.sogone.music.service.AlbumService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/albums")
@RequiredArgsConstructor
public class AlbumController {
	private final AlbumService albumService;

	@GetMapping("/{appleId}")
	public ResponseEntity<ApiResponse<AlbumResponse>> getAlbum(
		@PathVariable String appleId,
		@AuthenticationPrincipal Long userId   // 공개 API: 비로그인이면 null
	) {
		AlbumResponse album = albumService.getAlbum(appleId, userId);

		return ResponseEntity.ok(ApiResponse.ok(album));
	}
}
