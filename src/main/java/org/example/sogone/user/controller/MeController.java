package org.example.sogone.user.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.user.dto.MeResponse;
import org.example.sogone.user.dto.PasswordChangeRequest;
import org.example.sogone.user.dto.ProfileUpdateRequest;
import org.example.sogone.user.dto.PushSettings;
import org.example.sogone.user.dto.WithdrawRequest;
import org.example.sogone.user.service.MeService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 내 정보·설정 (로그인 필요) */
@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class MeController {
	private final MeService meService;

	@GetMapping
	public ResponseEntity<ApiResponse<MeResponse>> getMe(@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(meService.getMe(userId)));
	}

	@PatchMapping
	public ResponseEntity<ApiResponse<MeResponse>> updateProfile(
		@RequestBody ProfileUpdateRequest request,
		@AuthenticationPrincipal Long userId
	) {
		return ResponseEntity.ok(ApiResponse.ok(meService.updateProfile(userId, request)));
	}

	@PutMapping("/password")
	public ResponseEntity<Void> changePassword(
		@RequestBody @Valid PasswordChangeRequest request,
		@AuthenticationPrincipal Long userId
	) {
		meService.changePassword(userId, request);
		return ResponseEntity.noContent().build();
	}

	// 탈퇴: DELETE /api/me { password, reason }
	@DeleteMapping
	public ResponseEntity<Void> withdraw(
		@RequestBody(required = false) WithdrawRequest request,
		@AuthenticationPrincipal Long userId
	) {
		meService.withdraw(userId, request == null ? new WithdrawRequest(null, null) : request);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/push-settings")
	public ResponseEntity<ApiResponse<PushSettings>> updatePushSettings(
		@RequestBody @Valid PushSettings settings,
		@AuthenticationPrincipal Long userId
	) {
		return ResponseEntity.ok(ApiResponse.ok(meService.updatePushSettings(userId, settings)));
	}
}
