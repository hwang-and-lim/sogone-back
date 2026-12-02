package org.example.sogone.user.dto;

import java.time.Instant;

/** 내 차단 목록 항목 (API 문서 2-6) */
public record BlockedUserItem(
	Long userId,
	String nickname,
	String profileImageUrl,
	Instant blockedAt
) {
}
