package org.example.sogone.auth.service;

import java.time.Duration;

import org.apache.commons.validator.routines.EmailValidator;
import org.example.sogone.auth.component.VerificationCodeMailer;
import org.example.sogone.auth.dto.EmailSendRequestDTO;
import org.example.sogone.auth.dto.EmailVerifyCodeRequestDTO;
import org.example.sogone.auth.entity.type.Provider;
import org.example.sogone.auth.repository.UserAuthProviderRepository;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.redis.RedisSingleDataService;
import org.example.sogone.util.EmailNormalizer;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class EmailVerifyService {
	private final VerificationCodeMailer mailer;
	private final RedisSingleDataService redisSingleDataService;
	private final UserAuthProviderRepository authProviderRepository;

	private final static Duration TTL_1_HOURS = Duration.ofHours(1);
	private final static Duration TTL_10_MINUTES = Duration.ofMinutes(10);
	private final static Duration TTL_5_MINUTES = Duration.ofMinutes(5);
	private final static String EMAIL_VERIFY_CODE = "email-verify:code:";
	private final static String EMAIL_VERIFY_ATTEMPTS = "email-verify:attempts:";
	private final static String EMAIL_VERIFY_SEND_COUNT = "email-verify:send-count:";
	private final static String EMAIL_VERIFIED = "email-verify:verified:";
	private final static String EMAIL_VERIFIED_VALUE = "1";

	public void joinEmail(EmailSendRequestDTO request) {
		String email = EmailNormalizer.normalizeEmail(request.email());
		if (!EmailValidator.getInstance().isValid(email)) {
			throw new BusinessException(ErrorCode.INVALID_EMAIL);
		}

		// 이메일로 이미 가입했으면 메일을 보내지 않는다 (발송 횟수도 늘리지 않음). 소셜만 있는 이메일은 가입 때 연결되므로 보낸다
		if (authProviderRepository.existsByProviderAndProviderUserId(Provider.LOCAL, email)) {
			throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
		}

		String sendCountKey = EMAIL_VERIFY_SEND_COUNT + email;
		checkAndIncreaseAttempts(sendCountKey, TTL_1_HOURS);

		String authCode = mailer.newCode();

		try {
			String attemptsKey = EMAIL_VERIFY_ATTEMPTS + email;
			String key = EMAIL_VERIFY_CODE + email;
			redisSingleDataService.setSingleData(key, authCode, TTL_10_MINUTES);
			redisSingleDataService.deleteSingleData(attemptsKey);
		} catch (Exception e) {
			throw new IllegalStateException("Redis 작업 중 오류가 발생했습니다.");
		}

		mailer.send(email, "이메일 인증 코드", authCode, TTL_10_MINUTES);
	}

	public void verifyEmailCode(EmailVerifyCodeRequestDTO request) {
		String email = EmailNormalizer.normalizeEmail(request.email());
		if (!EmailValidator.getInstance().isValid(email)) {
			throw new BusinessException(ErrorCode.INVALID_EMAIL);
		}

		if (request.code() == null || request.code().isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		String key = EMAIL_VERIFY_CODE + email;
		String attemptsKey = EMAIL_VERIFY_ATTEMPTS + email;
		String attempts = redisSingleDataService.getSingleData(attemptsKey);
		if (attempts != null && Integer.parseInt(attempts) >= 5) {
			throw new BusinessException(ErrorCode.TOO_MANY_ATTEMPTS);
		}

		if (!redisSingleDataService.isMatchCode(key, request.code())) {
			checkAndIncreaseAttempts(attemptsKey, TTL_10_MINUTES);

			throw new BusinessException(ErrorCode.NO_MATCH_CODE);
		}

		redisSingleDataService.deleteSingleData(key);

		String successKey = EMAIL_VERIFIED + email;
		redisSingleDataService.setSingleData(successKey, EMAIL_VERIFIED_VALUE, TTL_10_MINUTES);
	}

	public void consumeVerifiedEmail(String email) {
		String key = EMAIL_VERIFIED + email;
		if (!EMAIL_VERIFIED_VALUE.equals(redisSingleDataService.getSingleData(key))) {
			throw new BusinessException(ErrorCode.NOT_VERIFY_EMAIL);
		}

		redisSingleDataService.deleteSingleData(key);
	}

	private void checkAndIncreaseAttempts(String key, Duration ttl) {
		Long attempts = redisSingleDataService.increaseAttemptsCount(key);
		if (attempts != null && attempts == 1) {
			redisSingleDataService.setExpire(key, ttl);
		}

		if (attempts != null && attempts > 5) {
			throw new BusinessException(ErrorCode.TOO_MANY_ATTEMPTS);
		}
	}
}
