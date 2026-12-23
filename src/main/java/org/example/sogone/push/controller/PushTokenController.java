package org.example.sogone.push.controller;

import org.example.sogone.push.dto.PushTokenRequest;
import org.example.sogone.push.service.PushTokenService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 푸시 토큰 등록 (공개: refresh token으로 세션을 찾는다) */
@Tag(name = "13. 알림·푸시")
@RestController
@RequiredArgsConstructor
public class PushTokenController {
	private final PushTokenService pushTokenService;

	@Operation(summary = "푸시 토큰 등록·삭제")
	@PostMapping("/api/auth/push-token")
	public ResponseEntity<Void> register(@Valid @RequestBody PushTokenRequest request) {
		pushTokenService.register(request.refreshToken(), request.pushToken());
		return ResponseEntity.noContent().build();
	}
}
