package org.example.sogone.community.service;

import java.time.Duration;

import org.example.sogone.exception.RateLimitedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * 글·댓글 도배 방지 (API 문서 0-6). 사용자별 고정 창 카운터를 Redis에 둔다.
 * 글: 10분에 3개, 댓글: 1분에 5개 (넘으면 429 + Retry-After = 창이 끝날 때까지 남은 초).
 * Redis 장애면 막지 않는다 (도배 방지 때문에 글쓰기 자체가 멈추지 않게)
 */
@Slf4j
@Component
public class WriteRateLimiter {
	private final StringRedisTemplate redisTemplate;
	private final Limit post;
	private final Limit comment;

	record Limit(String name, int max, Duration window) {
	}

	public WriteRateLimiter(StringRedisTemplate redisTemplate,
		@Value("${community.rate-limit.post-max:3}") int postMax,
		@Value("${community.rate-limit.post-window:PT10M}") Duration postWindow,
		@Value("${community.rate-limit.comment-max:5}") int commentMax,
		@Value("${community.rate-limit.comment-window:PT1M}") Duration commentWindow) {
		this.redisTemplate = redisTemplate;
		this.post = new Limit("post", postMax, postWindow);
		this.comment = new Limit("comment", commentMax, commentWindow);
	}

	public void checkPost(Long userId) {
		check(post, userId);
	}

	public void checkComment(Long userId) {
		check(comment, userId);
	}

	private void check(Limit limit, Long userId) {
		String key = "rate:" + limit.name() + ":" + userId;
		long ttlSeconds;
		try {
			Long count = redisTemplate.opsForValue().increment(key);
			Long ttl = redisTemplate.getExpire(key);
			if (ttl == null || ttl < 0) {   // 새 창 (또는 만료 설정이 빠진 키)
				redisTemplate.expire(key, limit.window());
				ttl = limit.window().toSeconds();
			}
			if (count == null || count <= limit.max()) {
				return;
			}
			ttlSeconds = ttl;
		} catch (DataAccessException e) {
			log.warn("도배 방지 카운터를 쓰지 못해 통과시킴: {}", e.getMessage());
			return;
		}
		throw new RateLimitedException(Duration.ofSeconds(ttlSeconds));
	}
}
