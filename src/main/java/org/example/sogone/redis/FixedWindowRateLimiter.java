package org.example.sogone.redis;

import java.time.Duration;

import org.example.sogone.exception.RateLimitedException;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Redis 고정 창 카운터. 창 안에서 max번을 넘으면 429 + Retry-After(창이 끝날 때까지 남은 초).
 * Redis 장애면 막지 않는다 (제한 때문에 서비스 자체가 멈추지 않게)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FixedWindowRateLimiter {
	private final StringRedisTemplate redisTemplate;

	/** @throws RateLimitedException 한도를 넘은 요청 */
	public void check(String key, int max, Duration window) {
		long ttlSeconds;
		try {
			Long count = redisTemplate.opsForValue().increment(key);
			Long ttl = redisTemplate.getExpire(key);
			if (ttl == null || ttl < 0) {   // 새 창 (또는 만료 설정이 빠진 키)
				redisTemplate.expire(key, window);
				ttl = window.toSeconds();
			}
			if (count == null || count <= max) {
				return;
			}
			ttlSeconds = ttl;
		} catch (DataAccessException e) {
			log.warn("요청 제한 카운터를 쓰지 못해 통과시킴: {}", e.getMessage());
			return;
		}
		throw new RateLimitedException(Duration.ofSeconds(ttlSeconds));
	}
}
