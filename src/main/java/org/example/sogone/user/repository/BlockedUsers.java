package org.example.sogone.user.repository;

/**
 * 목록 API 공통 조건: 보는 사람(:viewerId)과 차단 관계(내가 차단했거나 나를 차단한)인 사용자를 뺀다.
 * 쿼리에 :viewerId 파라미터가 있어야 하고, 비로그인(null)이면 조건이 없다
 */
public final class BlockedUsers {
	private BlockedUsers() {
	}

	/** @param userIdColumn 걸러 낼 사용자 id 컬럼 (예: "u.id", "r.user_id") */
	public static String excludeFor(String userIdColumn) {
		return """
			AND (CAST(:viewerId AS BIGINT) IS NULL OR NOT EXISTS (
			      SELECT 1 FROM user_blocks ub
			      WHERE (ub.blocker_id = :viewerId AND ub.blocked_id = %1$s)
			         OR (ub.blocker_id = %1$s AND ub.blocked_id = :viewerId)))
			""".formatted(userIdColumn);
	}
}
