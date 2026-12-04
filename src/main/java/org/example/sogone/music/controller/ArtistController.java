package org.example.sogone.music.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.music.dto.ArtistAlbumsPage;
import org.example.sogone.music.dto.ArtistResponse;
import org.example.sogone.music.service.ArtistFollowService;
import org.example.sogone.music.service.ArtistService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "5. 음악 정보")
@RestController
@RequestMapping("/api/artists")
@RequiredArgsConstructor
public class ArtistController {
	private final ArtistService artistService;
	private final ArtistFollowService artistFollowService;

	@Operation(summary = "아티스트 상세")
	@GetMapping("/{appleId}")
	public ResponseEntity<ApiResponse<ArtistResponse>> getArtist(
		@PathVariable String appleId,
		@AuthenticationPrincipal Long userId   // 공개 API: 비로그인이면 null
	) {
		return ResponseEntity.ok(ApiResponse.ok(artistService.getArtist(appleId, userId)));
	}

	// 디스코그래피 더보기: GET /api/artists/{appleId}/albums?cursor=eyJvZmZzZXQiOjI1fQ
	@Operation(summary = "디스코그래피 더보기")
	@GetMapping("/{appleId}/albums")
	public ResponseEntity<ApiResponse<ArtistAlbumsPage>> getArtistAlbums(
		@PathVariable String appleId,
		@RequestParam(required = false) String cursor
	) {
		return ResponseEntity.ok(ApiResponse.ok(artistService.getArtistAlbums(appleId, cursor)));
	}

	// 팔로우: 이미 팔로우 중이어도 204 (로그인 필요)
	@Operation(summary = "아티스트 팔로우")
	@PutMapping("/{appleId}/follow")
	public ResponseEntity<Void> follow(
		@PathVariable String appleId,
		@AuthenticationPrincipal Long userId
	) {
		artistFollowService.follow(userId, appleId);
		return ResponseEntity.noContent().build();
	}

	// 팔로우 취소: 팔로우하지 않았어도 204 (로그인 필요)
	@Operation(summary = "아티스트 언팔로우")
	@DeleteMapping("/{appleId}/follow")
	public ResponseEntity<Void> unfollow(
		@PathVariable String appleId,
		@AuthenticationPrincipal Long userId
	) {
		artistFollowService.unfollow(userId, appleId);
		return ResponseEntity.noContent().build();
	}
}
