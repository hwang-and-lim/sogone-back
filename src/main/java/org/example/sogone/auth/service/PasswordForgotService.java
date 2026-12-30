package org.example.sogone.auth.service;

import java.time.Duration;
import java.util.Optional;

import org.apache.commons.validator.routines.EmailValidator;
import org.example.sogone.auth.component.VerificationCodeMailer;
import org.example.sogone.auth.dto.EmailSendRequestDTO;
import org.example.sogone.auth.dto.PasswordForgotConfirmRequestDTO;
import org.example.sogone.auth.entity.UserAuthProvider;
import org.example.sogone.auth.entity.type.Provider;
import org.example.sogone.auth.repository.UserAuthProviderRepository;
import org.example.sogone.auth.repository.UserSessionRepository;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.redis.FixedWindowRateLimiter;
import org.example.sogone.redis.RedisSingleDataService;
import org.example.sogone.security.ratelimit.PasswordAttemptLimiter;
import org.example.sogone.util.EmailNormalizer;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * 비밀번호 찾기: 이메일로 받은 코드로 비밀번호를 다시 정한다 (이메일로 가입한 계정만).
 * 가입 여부를 알 수 없도록 계정이 없어도 같은 응답을 준다. 가입 인증 코드와 섞이지 않게 Redis 키를 따로 쓴다
 */
@Service
@RequiredArgsConstructor
public class PasswordForgotService {
	private static final String CODE = "password-forgot:code:";
	private static final String ATTEMPTS = "password-forgot:attempts:";
	private static final String SEND_COUNT = "password-forgot:send-count:";
	private static final Duration CODE_TTL = Duration.ofMinutes(10);
	private static final Duration SEND_WINDOW = Duration.ofHours(1);
	private static final int MAX_SEND = 5;
	private static final int MAX_ATTEMPTS = 5;

	private final UserAuthProviderRepository authProviderRepository;
	private final UserSessionRepository userSessionRepository;
	private final RedisSingleDataService redis;
	private final FixedWindowRateLimiter rateLimiter;
	private final VerificationCodeMailer mailer;
	private final PasswordEncoder passwordEncoder;
	private final PasswordAttemptLimiter passwordAttemptLimiter;

	public void sendCode(EmailSendRequestDTO request) {
		String email = normalize(request.email());
		rateLimiter.check(SEND_COUNT + email, MAX_SEND, SEND_WINDOW);   // 계정이 없어도 세어 응답을 같게 한다
		if (findLocal(email).isEmpty()) {
			return;
		}

		String code = mailer.newCode();
		redis.setSingleData(CODE + email, code, CODE_TTL);
		redis.deleteSingleData(ATTEMPTS + email);
		mailer.send(email, "비밀번호 재설정 코드", code, CODE_TTL);
	}

	@Transactional
	public void confirm(PasswordForgotConfirmRequestDTO request) {
		String email = normalize(request.email());
		// 비교하기 전에 센다: 동시에 여러 번 보내도 한도를 넘겨 추측할 수 없다
		rateLimiter.check(ATTEMPTS + email, MAX_ATTEMPTS, CODE_TTL);
		if (!redis.isMatchCode(CODE + email, request.code())) {
			throw new BusinessException(ErrorCode.NO_MATCH_CODE);
		}
		UserAuthProvider local = findLocal(email).orElseThrow(() -> new BusinessException(ErrorCode.NO_MATCH_CODE));
		redis.deleteSingleData(CODE + email);

		local.changePassword(passwordEncoder.encode(request.newPassword()));
		passwordAttemptLimiter.reset(local.getId());   // 본인 확인을 마쳤으므로 로그인 제한도 푼다
		userSessionRepository.deleteAllByUserId(local.getUser().getId());
	}

	private Optional<UserAuthProvider> findLocal(String email) {
		return authProviderRepository.findByProviderAndProviderUserId(Provider.LOCAL, email);
	}

	private String normalize(String rawEmail) {
		String email = EmailNormalizer.normalizeEmail(rawEmail);
		if (!EmailValidator.getInstance().isValid(email)) {
			throw new BusinessException(ErrorCode.INVALID_EMAIL);
		}
		return email;
	}
}
