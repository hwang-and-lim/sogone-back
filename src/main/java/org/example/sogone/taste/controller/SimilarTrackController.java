package org.example.sogone.taste.controller;

import java.util.List;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.taste.dto.SimilarTrackItem;
import org.example.sogone.taste.service.SimilarTrackService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "9. 추천·홈")
@RestController
@RequiredArgsConstructor
public class SimilarTrackController {
	private final SimilarTrackService similarTrackService;

	/** 비슷한 곡 (공개): CF → 내용 기반 → 같은 아티스트·장르 순 */
	@Operation(summary = "비슷한 곡")
	@GetMapping("/api/tracks/{appleId}/similar")
	public ResponseEntity<ApiResponse<List<SimilarTrackItem>>> similar(
		@PathVariable String appleId,
		@RequestParam(defaultValue = "10") int size) {
		return ResponseEntity.ok(ApiResponse.ok(similarTrackService.getSimilar(appleId, size)));
	}
}
