package org.example.sogone.admin.genre;

import java.util.Map;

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
public class AdminGenreController {
	private final GenreTrackSeeder genreTrackSeeder;

	/** 앨범 표지가 없는 장르에 곡 채우기 */
	@Operation(summary = "장르별 곡 초기 채우기")
	@PostMapping("/api/admin/genres/seed-tracks")
	public ResponseEntity<ApiResponse<Map<String, Integer>>> seedTracks() {
		return ResponseEntity.ok(ApiResponse.ok(genreTrackSeeder.seed()));
	}
}
