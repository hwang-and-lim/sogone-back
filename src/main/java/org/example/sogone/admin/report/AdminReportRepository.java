package org.example.sogone.admin.report;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.report.dto.ReportTargetType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** 운영자 신고 조회·처리 */
@Repository
@RequiredArgsConstructor
public class AdminReportRepository {
	/** 처리 전(자동 블라인드 포함) · 처리 완료 */
	public static final List<String> OPEN = List.of("PENDING", "BLINDED");
	public static final List<String> DONE = List.of("DISMISSED", "ACTIONED");
	static final int PREVIEW_LENGTH = 100;

	private final NamedParameterJdbcTemplate jdbc;
	private final ObjectMapper objectMapper;

	public record GroupRow(String targetType, Long targetId, int reportCount, Map<String, Integer> reasons,
						   String status, Instant firstReportedAt) {
	}

	/** 같은 대상의 신고를 묶어 첫 신고가 오래된 순 */
	public List<GroupRow> findGroups(List<String> statuses, String targetType, int size, long offset) {
		return jdbc.query("""
				SELECT r.target_type, r.target_id, count(*) AS cnt, min(r.created_at) AS first_at,
				       (SELECT jsonb_object_agg(x.reason, x.c)::text FROM (
				            SELECT r2.reason, count(*) AS c FROM reports r2
				            WHERE r2.target_type = r.target_type AND r2.target_id = r.target_id
				              AND r2.status IN (:statuses)
				            GROUP BY r2.reason) x) AS reasons,
				       CASE WHEN bool_or(r.status = 'BLINDED') THEN 'BLINDED'
				            ELSE (array_agg(r.status ORDER BY r.handled_at DESC NULLS LAST, r.id DESC))[1] END AS status
				FROM reports r
				WHERE r.status IN (:statuses)""" + filter(targetType) + """

				GROUP BY r.target_type, r.target_id
				ORDER BY first_at, r.target_type, r.target_id
				LIMIT :size OFFSET :offset
				""", params(statuses, targetType).addValue("size", size).addValue("offset", offset),
			(rs, n) -> new GroupRow(rs.getString("target_type"), rs.getLong("target_id"), rs.getInt("cnt"),
				reasons(rs.getString("reasons")), rs.getString("status"), rs.getTimestamp("first_at").toInstant()));
	}

	public long countGroups(List<String> statuses, String targetType) {
		Long count = jdbc.queryForObject("""
				SELECT count(*) FROM (SELECT DISTINCT r.target_type, r.target_id FROM reports r
				WHERE r.status IN (:statuses)""" + filter(targetType) + ") g", params(statuses, targetType), Long.class);
		return count == null ? 0 : count;
	}

	private static String filter(String targetType) {
		return targetType == null ? "" : " AND r.target_type = :targetType";
	}

	private static MapSqlParameterSource params(List<String> statuses, String targetType) {
		return new MapSqlParameterSource("statuses", statuses).addValue("targetType", targetType);
	}

	private Map<String, Integer> reasons(String json) {
		return json == null ? Map.of() : new LinkedHashMap<>(objectMapper.readValue(json,
			new TypeReference<Map<String, Integer>>() {
			}));
	}

	/* ---------- 대상 ---------- */

	public record TargetRow(Long ownerId, String content, String status, Instant createdAt) {
		public String preview() {
			if (content == null) {
				return null;
			}
			return content.codePointCount(0, content.length()) <= PREVIEW_LENGTH ? content
				: content.substring(0, content.offsetByCodePoints(0, PREVIEW_LENGTH)) + "…";
		}
	}

	/** 대상 원문·작성자·상태 (삭제된 대상도 운영자는 본다) */
	public Optional<TargetRow> findTarget(ReportTargetType type, Long id) {
		String sql = switch (type) {
			case POST -> "SELECT user_id AS owner, title || E'\\n\\n' || body AS content, status, created_at FROM posts";
			case COMMENT -> "SELECT user_id AS owner, body AS content, status, created_at FROM comments";
			case TRACK_REVIEW ->
				// 글 없이 태그만 단 리뷰는 태그를 원문으로 보여 준다
				"SELECT user_id AS owner, COALESCE(review, (SELECT string_agg('#' || g.name, ' ' ORDER BY tt.created_at, g.id) "
					+ "FROM track_tags tt JOIN tags g ON g.id = tt.tag_id "
					+ "WHERE tt.user_id = track_ratings.user_id AND tt.track_id = track_ratings.track_id)) AS content, "
					+ "review_status AS status, created_at FROM track_ratings";
			case ALBUM_REVIEW ->
				"SELECT user_id AS owner, review AS content, review_status AS status, created_at FROM album_ratings";
			case USER -> "SELECT id AS owner, nickname || COALESCE(E'\\n' || bio, '') AS content, status, created_at FROM users";
			case COLLECTION ->
				"SELECT user_id AS owner, title || COALESCE(E'\\n' || description, '') AS content, status, created_at FROM collections";
		};
		return jdbc.query(sql + " WHERE id = :id", Map.of("id", id),
			(rs, n) -> new TargetRow(rs.getLong("owner"), rs.getString("content"), rs.getString("status"),
				rs.getTimestamp("created_at").toInstant())).stream().findFirst();
	}

	/** DISMISS면 블라인드만 풀고(NORMAL), REMOVE면 REMOVED. 사용자 대상은 바꾸지 않는다 */
	public void setTargetStatus(ReportTargetType type, Long id, String status) {
		String table = switch (type) {
			case POST -> "posts";
			case COMMENT -> "comments";
			case COLLECTION -> "collections";
			case TRACK_REVIEW -> "track_ratings";
			case ALBUM_REVIEW -> "album_ratings";
			case USER -> null;
		};
		if (table == null) {
			return;
		}
		String column = type == ReportTargetType.TRACK_REVIEW || type == ReportTargetType.ALBUM_REVIEW
			? "review_status" : "status";
		String condition = "NORMAL".equals(status) ? " AND " + column + " = 'BLINDED'" : "";
		jdbc.update("UPDATE " + table + " SET " + column + " = :status WHERE id = :id" + condition,
			Map.of("status", status, "id", id));
	}

	/* ---------- 신고 ---------- */

	public AdminReportDtos.Author findAuthor(Long userId, int sanctionCount) {
		return jdbc.query("SELECT id, nickname, status FROM users WHERE id = :id", Map.of("id", userId),
				(rs, n) -> new AdminReportDtos.Author(rs.getLong("id"), rs.getString("nickname"), rs.getString("status"),
					sanctionCount)).stream().findFirst()
			.orElse(new AdminReportDtos.Author(userId, null, null, sanctionCount));
	}

	public List<AdminReportDtos.ReportItem> findReports(ReportTargetType type, Long targetId) {
		return jdbc.query("""
				SELECT r.id, r.reporter_id, u.nickname, r.reason, r.detail, r.status, r.created_at, r.handled_by,
				       r.handled_at
				FROM reports r JOIN users u ON u.id = r.reporter_id
				WHERE r.target_type = :type AND r.target_id = :targetId
				ORDER BY r.created_at, r.id
				""", Map.of("type", type.name(), "targetId", targetId),
			(rs, n) -> new AdminReportDtos.ReportItem(rs.getLong("id"),
				new AdminReportDtos.Reporter(rs.getLong("reporter_id"), rs.getString("nickname")),
				rs.getString("reason"), rs.getString("detail"), rs.getString("status"),
				rs.getTimestamp("created_at").toInstant(), (Long)rs.getObject("handled_by"),
				instant(rs.getTimestamp("handled_at"))));
	}

	public record OpenReport(Long id, Long reporterId) {
	}

	/** 처리 전 신고 (FOR UPDATE) */
	public List<OpenReport> lockOpenReports(ReportTargetType type, Long targetId) {
		return jdbc.query("""
				SELECT id, reporter_id FROM reports
				WHERE target_type = :type AND target_id = :targetId AND status IN (:open)
				ORDER BY created_at, id FOR UPDATE
				""", Map.of("type", type.name(), "targetId", targetId, "open", OPEN),
			(rs, n) -> new OpenReport(rs.getLong("id"), rs.getLong("reporter_id")));
	}

	public boolean hasReports(ReportTargetType type, Long targetId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM reports WHERE target_type = :type AND target_id = :targetId)
				""", Map.of("type", type.name(), "targetId", targetId), Boolean.class));
	}

	public int closeReports(ReportTargetType type, Long targetId, String status, Long adminId) {
		return jdbc.update("""
				UPDATE reports SET status = :status, handled_by = :adminId, handled_at = now()
				WHERE target_type = :type AND target_id = :targetId AND status IN (:open)
				""", Map.of("status", status, "adminId", adminId, "type", type.name(), "targetId", targetId,
			"open", OPEN));
	}

	private static Instant instant(Timestamp timestamp) {
		return timestamp == null ? null : timestamp.toInstant();
	}
}
