package org.example.sogone.external.appleMusic.dto;

import java.time.Instant;

/**
 * 토큰 문자열과 만료 시간을 담음
 *
 * @param token
 * @param expiresAt
 */
public record CachedToken(
	String token, Instant expiresAt
) {
}
