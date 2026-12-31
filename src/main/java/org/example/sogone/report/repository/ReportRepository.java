package org.example.sogone.report.repository;

import java.sql.Types;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.rating.repository.RatingTarget;
import org.example.sogone.report.dto.ReportTargetType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 신고·자동 블라인드·곡 정보 오류 신고 */
@Repository
@RequiredArgsConstructor
public class ReportRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** 신고할 수 있는 대상의 작성자(USER면 그 사용자) id. 대상이 없으면 empty */
	public Optional<Long> findTargetOwner(ReportTargetType type, Long targetId) {
		String sql = switch (type) {
			case POST -> "SELECT user_id FROM posts WHERE id = :id AND deleted_at IS NULL";
			case COMMENT -> "SELECT user_id FROM comments WHERE id = :id AND deleted_at IS NULL";
			case TRACK_REVIEW -> "SELECT r.user_id FROM track_ratings r WHERE r.id = :id AND "
				+ RatingTarget.TRACK.hasReviewSql("r");
			case ALBUM_REVIEW -> "SELECT user_id FROM album_ratings WHERE id = :id AND review IS NOT NULL";
			case USER -> "SELECT id FROM users WHERE id = :id AND status <> 'DELETED' AND deleted_at IS NULL";
			case COLLECTION -> "SELECT user_id FROM collections WHERE id = :id AND deleted_at IS NULL AND is_public";
		};
		return jdbc.queryForList(sql, Map.of("id", targetId), Long.class).stream().findFirst();
	}

	/** 같은 대상에 대한 신고 처리를 한 줄로 세운다 (트랜잭션이 끝나면 풀림) */
	public void lockTarget(ReportTargetType type, Long targetId) {
		jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))",
			Map.of("key", "report:" + type.name() + ":" + targetId), Object.class);
	}

	/** @return 새 신고 id. 이미 신고했으면 empty */
	public Optional<Long> insert(Long reporterId, ReportTargetType type, Long targetId, String reason, String detail) {
		return jdbc.queryForList("""
				INSERT INTO reports (reporter_id, target_type, target_id, reason, detail)
				VALUES (:reporterId, :type, :targetId, :reason, :detail)
				ON CONFLICT (reporter_id, target_type, target_id) DO NOTHING
				RETURNING id
				""", new MapSqlParameterSource("reporterId", reporterId).addValue("type", type.name())
				.addValue("targetId", targetId).addValue("reason", reason).addValue("detail", detail, Types.VARCHAR),
			Long.class).stream().findFirst();
	}

	public int countPending(ReportTargetType type, Long targetId) {
		Integer count = jdbc.queryForObject("""
				SELECT count(*) FROM reports WHERE target_type = :type AND target_id = :targetId AND status = 'PENDING'
				""", Map.of("type", type.name(), "targetId", targetId), Integer.class);
		return count == null ? 0 : count;
	}

	/** 대상을 가리고(NORMAL일 때만) 대기 중인 신고들도 BLINDED로 */
	public void blind(ReportTargetType type, Long targetId) {
		String sql = switch (type) {
			case POST -> "UPDATE posts SET status = 'BLINDED' WHERE id = :id AND status = 'NORMAL'";
			case COMMENT -> "UPDATE comments SET status = 'BLINDED' WHERE id = :id AND status = 'NORMAL'";
			case TRACK_REVIEW ->
				"UPDATE track_ratings SET review_status = 'BLINDED' WHERE id = :id AND review_status = 'NORMAL'";
			case ALBUM_REVIEW ->
				"UPDATE album_ratings SET review_status = 'BLINDED' WHERE id = :id AND review_status = 'NORMAL'";
			case COLLECTION -> "UPDATE collections SET status = 'BLINDED' WHERE id = :id AND status = 'NORMAL'";
			case USER -> throw new IllegalArgumentException("사용자는 자동 블라인드하지 않음");
		};
		jdbc.update(sql, Map.of("id", targetId));
		jdbc.update("""
				UPDATE reports SET status = 'BLINDED'
				WHERE target_type = :type AND target_id = :targetId AND status = 'PENDING'
				""", Map.of("type", type.name(), "targetId", targetId));
	}

	/* ---------- 곡 정보 오류 ---------- */

	public void lockTrackError(Long userId, Long trackId) {
		jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))",
			Map.of("key", "track-error:" + userId + ":" + trackId), Object.class);
	}

	public boolean hasRecentTrackError(Long userId, Long trackId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM track_error_reports
				               WHERE user_id = :userId AND track_id = :trackId AND created_at > now() - INTERVAL '24 hours')
				""", Map.of("userId", userId, "trackId", trackId), Boolean.class));
	}

	public Long insertTrackError(Long userId, Long trackId, String errorType, String service, String memo) {
		return jdbc.queryForObject("""
				INSERT INTO track_error_reports (user_id, track_id, error_type, service, memo)
				VALUES (:userId, :trackId, :errorType, :service, :memo) RETURNING id
				""", new MapSqlParameterSource("userId", userId).addValue("trackId", trackId)
				.addValue("errorType", errorType).addValue("service", service, Types.VARCHAR)
				.addValue("memo", memo, Types.VARCHAR),
			Long.class);
	}
}
