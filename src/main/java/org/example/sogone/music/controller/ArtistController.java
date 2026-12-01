package org.example.sogone.music.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.music.dto.ArtistResponse;
import org.example.sogone.music.service.ArtistService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/artists")
@RequiredArgsConstructor
public class ArtistController {
	private final ArtistService artistService;

	@GetMapping("/{appleId}")
	public ResponseEntity<ApiResponse<ArtistResponse>> getArtist(
		@PathVariable String appleId
	) {
		ArtistResponse artist = artistService.getArtist(appleId);

		return ResponseEntity.ok(ApiResponse.ok(artist));
	}
}
