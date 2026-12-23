package org.example.sogone.notification.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.notification.dto.NotificationItem;
import org.example.sogone.notification.dto.UnreadCountResponse;
import org.example.sogone.notification.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 내 알림 (로그인) */
@Tag(name = "13. 알림·푸시")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {
	private final NotificationService notificationService;

	@Operation(summary = "알림 목록")
	@GetMapping
	public ResponseEntity<ApiResponse<PageResponse<NotificationItem>>> getNotifications(
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(notificationService.getNotifications(userId, page, size)));
	}

	@Operation(summary = "안 읽은 알림 수")
	@GetMapping("/unread-count")
	public ResponseEntity<ApiResponse<UnreadCountResponse>> countUnread(@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(new UnreadCountResponse(notificationService.countUnread(userId))));
	}

	@Operation(summary = "알림 읽음")
	@PutMapping("/{notificationId}/read")
	public ResponseEntity<Void> markRead(@PathVariable Long notificationId, @AuthenticationPrincipal Long userId) {
		notificationService.markRead(userId, notificationId);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "알림 모두 읽음")
	@PutMapping("/read-all")
	public ResponseEntity<Void> markAllRead(@AuthenticationPrincipal Long userId) {
		notificationService.markAllRead(userId);
		return ResponseEntity.noContent().build();
	}
}
