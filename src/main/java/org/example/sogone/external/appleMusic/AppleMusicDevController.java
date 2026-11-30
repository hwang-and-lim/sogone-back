package org.example.sogone.external.appleMusic;

import java.util.List;

import org.example.sogone.global.common.ApiResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/**
 * Apple Music 연동 확인용 임시 API (로컬 전용).
 * - local 프로필에서만 빈으로 등록되므로 운영·테스트 환경에는 존재하지 않는다
 * - 곡 상세 API(GET /api/tracks/{appleId})가 생기면 삭제한다
 * - /api/** 규칙에 따라 로그인(access token)이 필요하다
 */
@Profile("local")
@RestController
@RequestMapping("/api/dev/apple-music")
@RequiredArgsConstructor
public class AppleMusicDevController {
	private final AppleMusicClient appleMusicClient;

	// 통합 검색: GET /api/dev/apple-music/search?term=하현상
	@GetMapping("/search")
	public ResponseEntity<ApiResponse<CatalogSearchResult>> search(@RequestParam String term) {
		return ResponseEntity.ok(ApiResponse.ok(appleMusicClient.search(term)));
	}

	// 곡만 검색 (곡 탭 "더보기" 용도): GET /api/dev/apple-music/search/tracks?term=하현상&limit=5&offset=5
	@GetMapping("/search/tracks")
	public ResponseEntity<ApiResponse<List<CatalogTrack>>> searchTracks(
		@RequestParam String term,
		@RequestParam(defaultValue = "5") int limit,
		@RequestParam(required = false) Integer offset
	) {
		return ResponseEntity.ok(ApiResponse.ok(appleMusicClient.searchTracks(term, limit, offset)));
	}
}
