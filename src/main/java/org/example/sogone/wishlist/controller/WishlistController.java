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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;

/** 들어볼래요·듣기 기록 (로그인 필요) */
@Tag(name = "8. 들어볼래요·인생곡·듣기 기록")
@RestController
@RequiredArgsConstructor
public class WishlistController {
	private static final Set<String> PLATFORMS = Set.of("IOS", "ANDROID", "WEB");

	private final WishlistService wishlistService;

	// GET /api/me/wishlist?filter=UNRATED&page=0
	@Operation(summary = "들어볼래요 목록")
	@GetMapping("/api/me/wishlist")
	public ResponseEntity<ApiResponse<PageResponse<WishlistItem>>> getWishlist(
		@RequestParam(defaultValue = "ALL") WishlistFilter filter,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(wishlistService.getItems(userId, filter, page, size)));
	}

	@Operation(summary = "들어볼래요에 담기")
	@PutMapping("/api/me/wishlist/{appleId}")
	public ResponseEntity<Void> add(
		@PathVariable String appleId,
		@RequestBody(required = false) WishlistAddRequest request,
		@AuthenticationPrincipal Long userId) {
		wishlistService.add(userId, appleId, request == null ? new WishlistAddRequest(null, null) : request);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "들어볼래요에서 빼기")
	@DeleteMapping("/api/me/wishlist/{appleId}")
	public ResponseEntity<Void> remove(@PathVariable String appleId, @AuthenticationPrincipal Long userId) {
		wishlistService.remove(userId, appleId);
		return ResponseEntity.noContent().build();
	}

	// 듣기 기록 1개 → 202. 플랫폼은 X-Platform 헤더 (IOS·ANDROID·WEB)
	@Operation(summary = "듣기 기록 1건")
	@PostMapping("/api/events/listen")
	public ResponseEntity<Void> listen(
		@RequestBody @Valid ListenEventRequest event,
		@RequestHeader(name = "X-Platform", required = false) String platform,
		@AuthenticationPrincipal Long userId) {
		wishlistService.record(userId, List.of(event), normalize(platform));
		return ResponseEntity.accepted().build();
	}

	// 여러 개를 모아서 (최대 50개)
	@Operation(summary = "듣기 기록 여러 건")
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
