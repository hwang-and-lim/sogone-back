package org.example.sogone.music.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.music.dto.AlbumResponse;
import org.example.sogone.music.service.AlbumService;
import org.springframework.http.ResponseEntity;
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
		@PathVariable String appleId
	) {
		AlbumResponse album = albumService.getAlbum(appleId);

		return ResponseEntity.ok(ApiResponse.ok(album));
	}
}
