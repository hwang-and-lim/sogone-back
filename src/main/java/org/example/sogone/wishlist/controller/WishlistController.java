package org.example.sogone.wishlist.controller;

import java.util.List;
import java.util.Set;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.wishlist.dto.ListenEventRequest;
import org.example.sogone.wishlist.dto.WishlistAddRequest;
import org.example.sogone.wishlist.dto.WishlistFilter;
import org.example.sogone.wishlist.dto.WishlistItem;
import org.example.sogone.wishlist.service.WishlistService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;

/** 들어볼래요·듣기 기록 (로그인 필요) */
@RestController
@RequiredArgsConstructor
public class WishlistController {
	private static final Set<String> PLATFORMS = Set.of("IOS", "ANDROID", "WEB");

	private final WishlistService wishlistService;

	// GET /api/me/wishlist?filter=UNRATED&page=0
	@GetMapping("/api/me/wishlist")
	public ResponseEntity<ApiResponse<PageResponse<WishlistItem>>> getWishlist(
		@RequestParam(defaultValue = "ALL") WishlistFilter filter,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(wishlistService.getItems(userId, filter, page, size)));
	}

	@PutMapping("/api/me/wishlist/{appleId}")
	public ResponseEntity<Void> add(
		@PathVariable String appleId,
		@RequestBody(required = false) WishlistAddRequest request,
		@AuthenticationPrincipal Long userId) {
		wishlistService.add(userId, appleId, request == null ? new WishlistAddRequest(null, null) : request);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/api/me/wishlist/{appleId}")
	public ResponseEntity<Void> remove(@PathVariable String appleId, @AuthenticationPrincipal Long userId) {
		wishlistService.remove(userId, appleId);
		return ResponseEntity.noContent().build();
	}

	// 듣기 기록 1개 → 202. 플랫폼은 X-Platform 헤더 (IOS·ANDROID·WEB)
	@PostMapping("/api/events/listen")
	public ResponseEntity<Void> listen(
		@RequestBody @Valid ListenEventRequest event,
		@RequestHeader(name = "X-Platform", required = false) String platform,
		@AuthenticationPrincipal Long userId) {
		wishlistService.record(userId, List.of(event), normalize(platform));
		return ResponseEntity.accepted().build();
	}

	// 여러 개를 모아서 (최대 50개)
	@PostMapping("/api/events/listen/batch")
	public ResponseEntity<Void> listenBatch(
		@RequestBody @Valid BatchRequest request,
		@RequestHeader(name = "X-Platform", required = false) String platform,
		@AuthenticationPrincipal Long userId) {
		wishlistService.record(userId, request.events(), normalize(platform));
		return ResponseEntity.accepted().build();
	}

	/** 모르는 플랫폼 값은 저장하지 않는다 */
	private static String normalize(String platform) {
		return platform != null && PLATFORMS.contains(platform.toUpperCase()) ? platform.toUpperCase() : null;
	}

	public record BatchRequest(@NotNull List<@Valid ListenEventRequest> events) {
	}
}
