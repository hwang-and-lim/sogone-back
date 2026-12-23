package org.example.sogone.push.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 푸시 토큰 등록·삭제 (API 문서 1-6).
 *
 * @param refreshToken 이 기기의 세션을 찾는 값 (access token에는 세션 정보가 없음)
 * @param pushToken    FCM·APNs 토큰. null이면 지운다
 */
public record PushTokenRequest(
	@NotBlank(message = "refresh token이 필요합니다")
	String refreshToken,
	@Size(max = 4096, message = "푸시 토큰이 너무 깁니다")
	String pushToken
) {
}
