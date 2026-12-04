package org.example.sogone.admin.user;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.admin.user.AdminUserDtos.ReceivedReport;
import org.example.sogone.admin.user.AdminUserDtos.Stats;
import org.example.sogone.admin.user.AdminUserDtos.UserRow;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 운영자 사용자 검색·상세·권한 */
@Repository
@RequiredArgsConstructor
public class AdminUserRepository {
	/** 신고 → 신고받은 사용자 (사용자 신고는 그 사용자, 콘텐츠 신고는 작성자) */
	static final String REPORT_OWNERS = """
		SELECT r.id, r.target_type, r.target_id, r.reason, r.status, r.created_at,
		       CASE r.target_type
		           WHEN 'USER' THEN r.target_id
		           WHEN 'POST' THEN (SELECT user_id FROM posts WHERE id = r.target_id)
		           WHEN 'COMMENT' THEN (SELECT user_id FROM comments WHERE id = r.target_id)
		           WHEN 'TRACK_REVIEW' THEN (SELECT user_id FROM track_ratings WHERE id = r.target_id)
		           WHEN 'ALBUM_REVIEW' THEN (SELECT user_id FROM album_ratings WHERE id = r.target_id)
		           WHEN 'COLLECTION' THEN (SELECT user_id FROM collections WHERE id = r.target_id)
		       END AS owner_id
		FROM reports r""";

	/** 사용자 대표 이메일: 이메일 가입 우선, 없으면 먼저 연결한 소셜 계정 */
	private static final String EMAIL = """
		(SELECT p.email FROM user_auth_providers p WHERE p.user_id = u.id AND p.email IS NOT NULL
		 ORDER BY (p.provider = 'LOCAL') DESC, p.id LIMIT 1)""";

	private final NamedParameterJdbcTemplate jdbc;

	public List<UserRow> search(String q, String status, int size, long offset) {
		MapSqlParameterSource params = params(q, status).addValue("size", size).addValue("offset", offset);
		List<Row> rows = jdbc.query("SELECT u.id, u.nickname, " + EMAIL + """
				 AS email, u.status, u.role, u.created_at, u.last_active_at
				FROM users u
				""" + where(q, status) + " ORDER BY u.id DESC LIMIT :size OFFSET :offset", params, this::row);
		Map<Long, Integer> reported = reportedCounts(rows.stream().map(Row::id).toList());
		return rows.stream().map(r -> r.toUserRow(reported.getOrDefault(r.id, 0))).toList();
	}

	public long count(String q, String status) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM users u " + where(q, status), params(q, status),
			Long.class);
		return count == null ? 0 : count;
	}

	/** q: 숫자면 사용자 id도, 닉네임·이메일 일부 (대소문자 무시) */
	private static String where(String q, String status) {
		StringBuilder where = new StringBuilder("WHERE TRUE ");
		if (q != null) {
			where.append("""
				AND (u.nickname ILIKE :pattern ESCAPE '\\'
				     OR EXISTS (SELECT 1 FROM user_auth_providers p WHERE p.user_id = u.id AND p.email ILIKE :pattern ESCAPE '\\')
				     OR u.id = :qId)
				""");
		}
		if (status != null) {
			where.append("AND u.status = :status ");
		}
		return where.toString();
	}

	private static MapSqlParameterSource params(String q, String status) {
		Long qId = null;
		if (q != null && q.matches("\\d{1,18}")) {
			qId = Long.valueOf(q);
		}
		String pattern = q == null ? null
			: "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		return new MapSqlParameterSource("pattern", pattern).addValue("qId", qId, java.sql.Types.BIGINT)
			.addValue("status", status);
	}

	public Optional<UserRow> find(Long userId) {
		return jdbc.query("SELECT u.id, u.nickname, " + EMAIL + """
				 AS email, u.status, u.role, u.created_at, u.last_active_at
				FROM users u WHERE u.id = :id
				""", Map.of("id", userId), this::row).stream().findFirst()
			.map(r -> r.toUserRow(reportedCounts(List.of(userId)).getOrDefault(userId, 0)));
	}

	public Optional<Instant> findRestrictedUntil(Long userId) {
		return jdbc.query("SELECT restricted_until FROM users WHERE id = :id", Map.of("id", userId),
			(rs, n) -> Optional.ofNullable(instant(rs.getTimestamp("restricted_until")))).stream().findFirst()
			.flatMap(o -> o);
	}

	private Map<Long, Integer> reportedCounts(Collection<Long> userIds) {
		Map<Long, Integer> counts = new HashMap<>();
		if (!userIds.isEmpty()) {
			jdbc.query("SELECT owner_id, count(*) AS c FROM (" + REPORT_OWNERS + ") o WHERE owner_id IN (:ids) GROUP BY owner_id",
				Map.of("ids", userIds), rs -> {
					counts.put(rs.getLong("owner_id"), rs.getInt("c"));
				});
		}
		return counts;
	}

	public List<String> findProviders(Long userId) {
		return jdbc.queryForList("SELECT provider FROM user_auth_providers WHERE user_id = :id ORDER BY id",
			Map.of("id", userId), String.class);
	}

	public Stats findStats(Long userId) {
		return jdbc.query("""
				SELECT COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.review_count, 0) AS review_count,
				       COALESCE(s.follower_count, 0) AS follower_count, COALESCE(s.following_count, 0) AS following_count,
				       (SELECT count(*) FROM posts p WHERE p.user_id = :id AND p.deleted_at IS NULL) AS post_count
				FROM users u LEFT JOIN user_stats s ON s.user_id = u.id WHERE u.id = :id
				""", Map.of("id", userId),
			(rs, n) -> new Stats(rs.getInt("rating_count"), rs.getInt("review_count"), rs.getInt("follower_count"),
				rs.getInt("following_count"), rs.getInt("post_count"))).getFirst();
	}

	/** 받은 신고 최근 50건 */
	public List<ReceivedReport> findReceivedReports(Long userId) {
		return jdbc.query("SELECT * FROM (" + REPORT_OWNERS + """
				) o WHERE owner_id = :id ORDER BY created_at DESC, id DESC LIMIT 50
				""", Map.of("id", userId),
			(rs, n) -> new ReceivedReport(rs.getLong("id"), rs.getString("target_type"), rs.getLong("target_id"),
				rs.getString("reason"), rs.getString("status"), rs.getTimestamp("created_at").toInstant()));
	}

	public int countActiveSessions(Long userId) {
		Integer count = jdbc.queryForObject(
			"SELECT count(*) FROM user_sessions WHERE user_id = :id AND expires_at > now()", Map.of("id", userId),
			Integer.class);
		return count == null ? 0 : count;
	}

	/** @return 바꾸기 전 role (ROLE_ 빼고). 탈퇴한 사용자면 empty */
	public Optional<String> lockRole(Long userId) {
		return jdbc.queryForList("""
				SELECT role FROM users WHERE id = :id AND status <> 'DELETED' AND deleted_at IS NULL FOR UPDATE
				""", Map.of("id", userId), String.class).stream().findFirst().map(AdminUserRepository::stripRole);
	}

	public void updateRole(Long userId, String role) {
		jdbc.update("UPDATE users SET role = :role, updated_at = now() WHERE id = :id",
			Map.of("id", userId, "role", "ROLE_" + role));
	}

	public boolean exists(Long userId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM users WHERE id = :id AND status <> 'DELETED' AND deleted_at IS NULL)
				""", Map.of("id", userId), Boolean.class));
	}

	private record Row(Long id, String nickname, String email, String status, String role, Instant createdAt,
					   Instant lastActiveAt) {
		UserRow toUserRow(int reportedCount) {
			return new UserRow(id, nickname, email, status, role, reportedCount, createdAt, lastActiveAt);
		}
	}

	private Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		return new Row(rs.getLong("id"), rs.getString("nickname"), rs.getString("email"), rs.getString("status"),
			stripRole(rs.getString("role")), rs.getTimestamp("created_at").toInstant(),
			instant(rs.getTimestamp("last_active_at")));
	}

	private static String stripRole(String role) {
		return role != null && role.startsWith("ROLE_") ? role.substring(5) : role;
	}

	private static Instant instant(Timestamp timestamp) {
		return timestamp == null ? null : timestamp.toInstant();
	}
}
