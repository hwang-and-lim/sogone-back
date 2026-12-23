package org.example.sogone.user.dto;

import java.time.Instant;

/** 내 정보 (API 문서 2-1) */
public record MeResponse(
	Long userId,
	String nickname,
	String bio,
	String profileImageUrl,
	String role,             // USER · ADMIN
	String status,           // ACTIVE · RESTRICTED
	Instant restrictedUntil,
	boolean onboarded,
	String email,            // LOCAL 이메일, 없으면 첫 소셜 수단의 이메일, 없으면 null
	boolean emailVerified,
	PushSettings pushSettings,
	Stats stats,
	int unreadNotificationCount,
	Instant createdAt
) {
	public record Stats(int ratingCount, int albumRatingCount, int reviewCount, int followerCount, int followingCount) {
	}
}
