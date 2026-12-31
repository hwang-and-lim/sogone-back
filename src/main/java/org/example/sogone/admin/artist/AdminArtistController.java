package org.example.sogone.admin.artist;

import org.example.sogone.global.common.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "15. 운영자")
@RestController
@RequiredArgsConstructor
public class AdminArtistController {
	private final AdminArtistTrackService adminArtistTrackService;

	/** 온보딩·팔로우 아티스트의 인기곡 저장 예약 (뒤에서 천천히 처리) */
	@Operation(summary = "추천에 쓸 기본 곡 채우기")
	@PostMapping("/api/admin/artists/fill-tracks")
	public ResponseEntity<ApiResponse<AdminArtistTrackService.FillResult>> fillTracks() {
		return ResponseEntity.ok(ApiResponse.ok(adminArtistTrackService.requestFill()));
	}
}
