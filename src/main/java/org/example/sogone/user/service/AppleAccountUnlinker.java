package org.example.sogone.user.service;

import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * 탈퇴한 사용자의 애플 계정 연결 해제 (Apple /auth/revoke).
 *
 * 지금은 실제로 호출하지 않고 로그만 남긴다. Apple revoke에는
 *  1) 로그인 때 authorizationCode를 교환해 받은 Apple refresh token(또는 access token) 저장
 *  2) Sign in with Apple 키(.p8)로 만든 client_secret
 * 이 필요한데, 지금 애플 로그인은 ID 토큰만 검증하고 둘 다 없다. 키를 발급받으면 이 클래스만 구현하면 된다
 */
@Slf4j
@Component
public class AppleAccountUnlinker {

	public void unlink(Long userId) {
		log.warn("애플 연결 해제 미구현: Apple revoke 설정(토큰 저장·Sign in with Apple 키)이 없어 건너뜀 userId={}", userId);
	}
}
