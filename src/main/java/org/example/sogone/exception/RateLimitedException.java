package org.example.sogone.exception;

import java.time.Duration;

import lombok.Getter;

/** 도배 방지 제한을 넘은 요청 → 429 TOO_MANY_REQUESTS + Retry-After 헤더(초) */
@Getter
public class RateLimitedException extends BusinessException {
	private final Duration retryAfter;

	public RateLimitedException(Duration retryAfter) {
		super(ErrorCode.TOO_MANY_REQUESTS);
		this.retryAfter = retryAfter;
	}
}
