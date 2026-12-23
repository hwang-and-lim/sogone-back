package org.example.sogone.admin.sanction;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class SanctionRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public record UserState(String status, Instant restrictedUntil) {
	}

	/** 탈퇴하지 않은 사용자의 상태 (FOR UPDATE) */
	public Optional<UserState> lockUser(Long userId) {
		return jdbc.query("""
				SELECT status, restricted_until FROM users
				WHERE id = :id AND status <> 'DELETED' AND deleted_at IS NULL FOR UPDATE
				""", Map.of("id", userId),
			(rs, n) -> new UserState(rs.getString("status"), instant(rs.getTimestamp("restricted_until"))))
			.stream().findFirst();
	}

	public void restrict(Long userId, Instant until) {
		jdbc.update("""
				UPDATE users SET status = 'RESTRICTED', restricted_until = :until, updated_at = now() WHERE id = :id
				""", new MapSqlParameterSource("id", userId).addValue("until", timestamp(until), Types.TIMESTAMP));
	}

	public void activate(Long userId) {
		jdbc.update("""
				UPDATE users SET status = 'ACTIVE', restricted_until = NULL, updated_at = now() WHERE id = :id
				""", Map.of("id", userId));
	}

	/** 모든 세션 삭제 → 다시 로그인해야 함. @return 지운 세션 수 */
	public int deleteSessions(Long userId) {
		return jdbc.update("DELETE FROM user_sessions WHERE user_id = :id", Map.of("id", userId));
	}

	public Long insert(Long userId, SanctionAction action, Integer durationDays, Instant startsAt, Instant endsAt,
		String reason, String internalMemo, Long reportId, Long createdBy) {
		return jdbc.queryForObject("""
				INSERT INTO user_sanctions (user_id, action, duration_days, starts_at, ends_at, reason, internal_memo,
				                            report_id, created_by)
				VALUES (:userId, :action, :durationDays, :startsAt, :endsAt, :reason, :memo, :reportId, :createdBy)
				RETURNING id
				""", new MapSqlParameterSource("userId", userId).addValue("action", action.name())
				.addValue("durationDays", durationDays, Types.INTEGER)
				.addValue("startsAt", timestamp(startsAt), Types.TIMESTAMP)
				.addValue("endsAt", timestamp(endsAt), Types.TIMESTAMP)
				.addValue("reason", reason).addValue("memo", internalMemo, Types.VARCHAR)
				.addValue("reportId", reportId, Types.BIGINT).addValue("createdBy", createdBy),
			Long.class);
	}

	public record PendingPermanent(Long userId, Long createdBy, String reason, Long approvedBy) {
	}

	/** 영구 제한 요청 (FOR UPDATE). 다른 종류면 empty */
	public Optional<PendingPermanent> lockPermanent(Long sanctionId) {
		return jdbc.query("""
				SELECT user_id, created_by, reason, approved_by FROM user_sanctions
				WHERE id = :id AND action = 'PERMANENT' FOR UPDATE
				""", Map.of("id", sanctionId),
			(rs, n) -> new PendingPermanent(rs.getLong("user_id"), rs.getLong("created_by"), rs.getString("reason"),
				(Long)rs.getObject("approved_by"))).stream().findFirst();
	}

	public void approve(Long sanctionId, Long approvedBy) {
		jdbc.update("UPDATE user_sanctions SET approved_by = :approvedBy, starts_at = now() WHERE id = :id",
			Map.of("id", sanctionId, "approvedBy", approvedBy));
	}

	/** 기간이 지난 제한을 푼다 (영구 제한은 restricted_until이 없어 그대로). @return 풀린 사용자 수 */
	public int releaseExpired() {
		return jdbc.update("""
				UPDATE users SET status = 'ACTIVE', restricted_until = NULL, updated_at = now()
				WHERE status = 'RESTRICTED' AND restricted_until IS NOT NULL AND restricted_until <= now()
				""", Map.of());
	}

	public boolean reportExists(Long reportId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM reports WHERE id = :id)",
			Map.of("id", reportId), Boolean.class));
	}

	/** 누적 위반 수 (해제 기록 제외) */
	public int countSanctions(Long userId) {
		Integer count = jdbc.queryForObject(
			"SELECT count(*) FROM user_sanctions WHERE user_id = :id AND action <> 'LIFTED'", Map.of("id", userId),
			Integer.class);
		return count == null ? 0 : count;
	}

	public record SanctionItem(Long sanctionId, String action, Integer durationDays, Instant startsAt, Instant endsAt,
							   String reason, String internalMemo, Long reportId, Long createdBy, Long approvedBy,
							   Instant createdAt) {
	}

	/** 제재 이력, 최신순 */
	public List<SanctionItem> findHistory(Long userId) {
		return jdbc.query("""
				SELECT id, action, duration_days, starts_at, ends_at, reason, internal_memo, report_id, created_by,
				       approved_by, created_at
				FROM user_sanctions WHERE user_id = :id ORDER BY created_at DESC, id DESC
				""", Map.of("id", userId),
			(rs, n) -> new SanctionItem(rs.getLong("id"), rs.getString("action"), (Integer)rs.getObject("duration_days"),
				instant(rs.getTimestamp("starts_at")), instant(rs.getTimestamp("ends_at")), rs.getString("reason"),
				rs.getString("internal_memo"), (Long)rs.getObject("report_id"), rs.getLong("created_by"),
				(Long)rs.getObject("approved_by"), rs.getTimestamp("created_at").toInstant()));
	}

	private static Instant instant(Timestamp timestamp) {
		return timestamp == null ? null : timestamp.toInstant();
	}

	private static Timestamp timestamp(Instant instant) {
		return instant == null ? null : Timestamp.from(instant);
	}
}
