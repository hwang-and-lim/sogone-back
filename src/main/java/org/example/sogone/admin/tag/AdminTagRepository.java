package org.example.sogone.admin.tag;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.admin.tag.AdminTagDtos.Candidate;
import org.example.sogone.admin.tag.AdminTagDtos.Creator;
import org.example.sogone.admin.tag.AdminTagDtos.MergeSuggestion;
import org.example.sogone.admin.tag.AdminTagDtos.TagRef;
import org.example.sogone.admin.tag.AdminTagDtos.TagRow;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class AdminTagRepository {
	/** 승격 후보 최소 사용자 수 (tag_stats 전체 장르 행) */
	static final int CANDIDATE_MIN_USERS = 30;
	private static final int SUGGESTION_LIMIT = 50;

	private static final String CANDIDATE_WHERE = """
		FROM tags t JOIN tag_stats s ON s.tag_id = t.id AND s.genre_id IS NULL
		WHERE NOT t.is_official AND t.canonical_tag_id IS NULL AND t.status = 'ACTIVE' AND s.user_count >= :min
		""";

	private final NamedParameterJdbcTemplate jdbc;

	public List<Candidate> findCandidates(int size, long offset) {
		return jdbc.query("""
				SELECT t.id, t.name, s.user_count, s.use_count, t.created_at, t.user_id, u.nickname,
				       (SELECT string_agg(name, '|' ORDER BY use_count DESC, name) FROM (
				            SELECT g.name, gs.use_count FROM tag_stats gs JOIN genres g ON g.id = gs.genre_id
				            WHERE gs.tag_id = t.id ORDER BY gs.use_count DESC, g.id LIMIT 2) x) AS top_genres
				""" + CANDIDATE_WHERE.replace("FROM tags t", "FROM tags t LEFT JOIN users u ON u.id = t.user_id") + """
				ORDER BY s.user_count DESC, t.id LIMIT :size OFFSET :offset
				""", Map.of("min", CANDIDATE_MIN_USERS, "size", size, "offset", offset),
			(rs, n) -> new Candidate(rs.getLong("id"), rs.getString("name"), rs.getInt("user_count"),
				rs.getInt("use_count"), split(rs.getString("top_genres")),
				rs.getObject("user_id") == null ? null : new Creator(rs.getLong("user_id"), rs.getString("nickname")),
				rs.getTimestamp("created_at").toInstant()));
	}

	public long countCandidates() {
		Long count = jdbc.queryForObject("SELECT count(*) " + CANDIDATE_WHERE, Map.of("min", CANDIDATE_MIN_USERS),
			Long.class);
		return count == null ? 0 : count;
	}

	/**
	 * 띄어쓰기를 지우면 이름이 같은 대표 태그끼리 묶어, 공식 → 사용자 많은 순 → 먼저 생긴 순으로 첫 태그를 대표로 제안.
	 * 다른 태그가 묶여 있는 태그는 묶을 수 없으니(한 단계만) 제안하지 않는다
	 */
	public List<MergeSuggestion> findMergeSuggestions() {
		return jdbc.query("""
				WITH c AS (
				    SELECT t.id, t.name, replace(t.name, ' ', '') AS k,
				           row_number() OVER (PARTITION BY replace(t.name, ' ', '')
				                              ORDER BY t.is_official DESC, COALESCE(s.user_count, 0) DESC, t.id) AS rn,
				           EXISTS (SELECT 1 FROM tags m WHERE m.canonical_tag_id = t.id) AS has_children
				    FROM tags t LEFT JOIN tag_stats s ON s.tag_id = t.id AND s.genre_id IS NULL
				    WHERE t.canonical_tag_id IS NULL AND t.status = 'ACTIVE')
				SELECT c.id, c.name, k.id AS canonical_id, k.name AS canonical_name
				FROM c JOIN c k ON k.k = c.k AND k.rn = 1
				WHERE c.rn > 1 AND NOT c.has_children
				ORDER BY c.id LIMIT :limit
				""", Map.of("limit", SUGGESTION_LIMIT),
			(rs, n) -> new MergeSuggestion(new TagRef(rs.getLong("id"), rs.getString("name")),
				new TagRef(rs.getLong("canonical_id"), rs.getString("canonical_name")), 1.0));
	}

	public List<TagRow> search(String q, Boolean official, String status, int size, long offset) {
		return jdbc.query("""
				SELECT t.id, t.name, t.is_official, t.category, t.status, t.show_in_chips, t.created_at,
				       t.canonical_tag_id, c.name AS canonical_name,
				       COALESCE(s.user_count, 0) AS user_count, COALESCE(s.use_count, 0) AS use_count
				FROM tags t
				LEFT JOIN tags c ON c.id = t.canonical_tag_id
				LEFT JOIN tag_stats s ON s.tag_id = t.id AND s.genre_id IS NULL
				""" + where(q, official, status) + " ORDER BY user_count DESC, t.id LIMIT :size OFFSET :offset",
			params(q, official, status).addValue("size", size).addValue("offset", offset), this::row);
	}

	public long count(String q, Boolean official, String status) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM tags t " + where(q, official, status),
			params(q, official, status), Long.class);
		return count == null ? 0 : count;
	}

	private static String where(String q, Boolean official, String status) {
		StringBuilder where = new StringBuilder("WHERE TRUE ");
		if (q != null) {
			where.append("AND t.name ILIKE :pattern ESCAPE '\\' ");
		}
		if (official != null) {
			where.append("AND t.is_official = :official ");
		}
		if (status != null) {
			where.append("AND t.status = :status ");
		}
		return where.toString();
	}

	private static MapSqlParameterSource params(String q, Boolean official, String status) {
		String pattern = q == null ? null
			: "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		return new MapSqlParameterSource("pattern", pattern).addValue("official", official, Types.BOOLEAN)
			.addValue("status", status);
	}

	/** 태그 한 줄 (FOR UPDATE) */
	public Optional<TagRow> lock(Long tagId) {
		return jdbc.query("""
				SELECT t.id, t.name, t.is_official, t.category, t.status, t.show_in_chips, t.created_at,
				       t.canonical_tag_id, NULL AS canonical_name, 0 AS user_count, 0 AS use_count
				FROM tags t WHERE t.id = :id FOR UPDATE
				""", Map.of("id", tagId), this::row).stream().findFirst();
	}

	public Optional<Long> findCreator(Long tagId) {
		return jdbc.query("SELECT user_id FROM tags WHERE id = :id AND user_id IS NOT NULL", Map.of("id", tagId),
			(rs, n) -> rs.getLong("user_id")).stream().findFirst();
	}

	public boolean hasChildren(Long tagId) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM tags WHERE canonical_tag_id = :id)", Map.of("id", tagId), Boolean.class));
	}

	public void promote(Long tagId, String category, boolean showInChips) {
		jdbc.update("""
				UPDATE tags SET is_official = true, category = :category, show_in_chips = :show,
				                promoted_at = COALESCE(promoted_at, now())
				WHERE id = :id
				""", Map.of("id", tagId, "category", category, "show", showInChips));
	}

	public void setCanonical(Long tagId, Long canonicalTagId) {
		jdbc.update("UPDATE tags SET canonical_tag_id = :canonical WHERE id = :id",
			new MapSqlParameterSource("id", tagId).addValue("canonical", canonicalTagId, Types.BIGINT));
	}

	public void setStatus(Long tagId, String status) {
		jdbc.update("UPDATE tags SET status = :status WHERE id = :id", Map.of("id", tagId, "status", status));
	}

	private TagRow row(ResultSet rs, int n) throws SQLException {
		Long canonicalId = (Long)rs.getObject("canonical_tag_id");
		return new TagRow(rs.getLong("id"), rs.getString("name"), rs.getBoolean("is_official"),
			rs.getString("category"), rs.getString("status"), rs.getBoolean("show_in_chips"),
			canonicalId == null ? null : new TagRef(canonicalId, rs.getString("canonical_name")),
			rs.getInt("user_count"), rs.getInt("use_count"), rs.getTimestamp("created_at").toInstant());
	}

	private static List<String> split(String joined) {
		return joined == null ? List.of() : Arrays.asList(joined.split("\\|"));
	}
}
