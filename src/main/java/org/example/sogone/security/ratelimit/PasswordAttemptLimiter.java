package org.example.sogone.security.ratelimit;

import java.time.Duration;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.exception.RateLimitedException;
import org.example.sogone.redis.FixedWindowRateLimiter;
import org.example.sogone.redis.RedisSingleDataService;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 비밀번호 시도 제한: 로그인 수단 하나에 IP마다 1시간에 5번.
 * 계정 전체를 잠그면 남이 일부러 틀려서 계정을 잠글 수 있으므로 틀린 IP만 막는다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PasswordAttemptLimiter {
	private static final int MAX_ATTEMPTS = 5;
	private static final Duration WINDOW = Duration.ofHours(1);

	private final FixedWindowRateLimiter rateLimiter;
	private final RedisSingleDataService redis;
	private final HttpServletRequest request;   // 현재 요청을 가리키는 프록시

	/**
	 * 비밀번호를 비교하기 전에 부른다. 먼저 세기 때문에 동시에 여러 번 보내도 한도를 넘지 못한다.
	 * @throws BusinessException 한도를 넘으면 ACCOUNT_LOCKED
	 */
	public void check(Long authProviderId) {
		try {
			rateLimiter.check(key(authProviderId), MAX_ATTEMPTS, WINDOW);
		} catch (RateLimitedException e) {
			throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
		}
	}

	/** 비밀번호가 맞았거나 본인 확인을 마쳤을 때 이 IP의 횟수를 지운다 */
	public void reset(Long authProviderId) {
		try {
			redis.deleteSingleData(key(authProviderId));
		} catch (DataAccessException e) {
			// Redis 장애 때문에 로그인이 실패하지 않게 한다
			log.warn("비밀번호 시도 횟수를 지우지 못함: {}", e.getMessage());
		}
	}

	private String key(Long authProviderId) {
		return "password-attempt:" + authProviderId + ":" + ClientIpResolver.resolve(request);
	}
}
