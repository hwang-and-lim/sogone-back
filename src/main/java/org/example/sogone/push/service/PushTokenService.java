package org.example.sogone.push.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.push.repository.PushRepository;
import org.example.sogone.security.jwt.RefreshTokenGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** 이 기기의 푸시 토큰 등록·삭제 (API 문서 1-6) */
@Service
@RequiredArgsConstructor
public class PushTokenService {
	private final PushRepository pushRepository;
	private final RefreshTokenGenerator refreshTokenGenerator;

	@Transactional
	public void register(String refreshToken, String pushToken) {
		PushRepository.SessionRef session = pushRepository.findSession(refreshTokenGenerator.hashToken(refreshToken))
			.filter(s -> !s.expired())
			.orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));
		String token = pushToken == null || pushToken.isBlank() ? null : pushToken.strip();
		if (token != null) {
			pushRepository.releaseToken(token, session.id());
		}
		pushRepository.updateToken(session.id(), token);
	}
}
