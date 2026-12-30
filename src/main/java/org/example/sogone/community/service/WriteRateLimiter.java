package org.example.sogone.community.service;

import java.time.Duration;

import org.example.sogone.redis.FixedWindowRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 글·댓글 도배 방지 (API 문서 0-6). 사용자별로 센다.
 * 글: 10분에 3개, 댓글: 1분에 5개 (넘으면 429 + Retry-After)
 */
@Component
public class WriteRateLimiter {
	private final FixedWindowRateLimiter rateLimiter;
	private final Limit post;
	private final Limit comment;

	record Limit(String name, int max, Duration window) {
	}

	public WriteRateLimiter(FixedWindowRateLimiter rateLimiter,
		@Value("${community.rate-limit.post-max:3}") int postMax,
		@Value("${community.rate-limit.post-window:PT10M}") Duration postWindow,
		@Value("${community.rate-limit.comment-max:5}") int commentMax,
		@Value("${community.rate-limit.comment-window:PT1M}") Duration commentWindow) {
		this.rateLimiter = rateLimiter;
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
		rateLimiter.check("rate:" + limit.name() + ":" + userId, limit.max(), limit.window());
	}
}
