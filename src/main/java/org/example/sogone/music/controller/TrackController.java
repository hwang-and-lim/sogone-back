package org.example.sogone.music.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.music.dto.TrackResponse;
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
	public ResponseEntity<ApiResponse<TrackResponse>> getTrack(
		@PathVariable String appleId
	) {
		TrackResponse track = trackService.getTrack(appleId);
		return ResponseEntity.ok(ApiResponse.ok(track));
	}
}
