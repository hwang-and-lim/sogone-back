package org.example.sogone.music.controller;

import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.music.service.TrackService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/tracks")
@RequiredArgsConstructor
public class TrackController {
	private final TrackService trackService;

	@GetMapping("/{appleId}")
	public ResponseEntity<ApiResponse<CatalogTrack>> getTrack(
		@PathVariable String appleId
	) {
		CatalogTrack track = trackService.getTrack(appleId);
		return ResponseEntity.ok(ApiResponse.ok(track));
	}
}
