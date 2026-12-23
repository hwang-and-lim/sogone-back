package org.example.sogone.admin.user;

import java.time.Instant;
import java.util.List;

import org.example.sogone.admin.sanction.SanctionRepository.SanctionItem;
import org.example.sogone.user.entity.type.Role;

import jakarta.validation.constraints.NotNull;

public final class AdminUserDtos {
	private AdminUserDtos() {
	}

	/**
	 * @param email         이메일 가입이면 그 이메일, 아니면 소셜 계정 이메일 (없으면 null)
	 * @param role          USER · ADMIN
	 * @param reportedCount 이 사용자와 이 사용자의 콘텐츠가 받은 신고 수
	 */
	public record UserRow(Long userId, String nickname, String email, String status, String role, int reportedCount,
						  Instant createdAt, Instant lastActiveAt) {
	}

	public record Stats(int ratingCount, int reviewCount, int followerCount, int followingCount, int postCount) {
	}

	public record ReceivedReport(Long reportId, String targetType, Long targetId, String reason, String status,
								 Instant createdAt) {
	}

	/** @param providers 로그인 수단 (LOCAL·KAKAO·GOOGLE·APPLE, 식별값은 주지 않음) */
	public record UserDetail(UserRow user, List<String> providers, Stats stats, List<ReceivedReport> receivedReports,
							 List<SanctionItem> sanctions, int activeSessionCount, Instant restrictedUntil) {
	}

	public record RoleRequest(@NotNull Role role) {
	}

	public record RoleResponse(Long userId, Role role) {
	}
}
