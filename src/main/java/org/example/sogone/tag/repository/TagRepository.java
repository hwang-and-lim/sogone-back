package org.example.sogone.tag.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.tag.dto.TagSummary;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 태그(tags)·곡 태그(track_tags)·태그 통계(tag_stats) */
@Repository
@RequiredArgsConstructor
public class TagRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** 이름으로 찾고 없으면 자유 태그로 만든다 (동시에 같은 이름을 만들어도 UNIQUE로 하나만 남는다) */
	public Long findOrCreate(String name, Long userId) {
		jdbc.update("INSERT INTO tags (name, user_id) VALUES (:name, :userId) ON CONFLICT (name) DO NOTHING",
			new MapSqlParameterSource().addValue("name", name).addValue("userId", userId));
		return jdbc.queryForObject("SELECT id FROM tags WHERE name = :name", Map.of("name", name), Long.class);
	}

	/** 숨김(HIDDEN) 등 활성이 아닌 태그인지 */
	public boolean isActive(Long tagId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("SELECT status = 'ACTIVE' FROM tags WHERE id = :id",
			Map.of("id", tagId), Boolean.class));
	}

	public List<Long> findMyTagIds(Long userId, Long trackId) {
		return jdbc.queryForList("SELECT tag_id FROM track_tags WHERE user_id = :userId AND track_id = :trackId",
			Map.of("userId", userId, "trackId", trackId), Long.class);
	}

	/** 이 곡에 내가 단 태그. 숨김·은퇴 태그는 다시 저장할 수 없으므로 뺀다. 비로그인(null)이면 빈 목록 */
	public List<TagSummary> findMyActiveTags(Long userId, Long trackId) {
		if (userId == null) {
			return List.of();
		}
		return jdbc.query("""
				SELECT g.id, g.name FROM track_tags tt JOIN tags g ON g.id = tt.tag_id
				WHERE tt.user_id = :userId AND tt.track_id = :trackId AND g.status = 'ACTIVE'
				ORDER BY tt.created_at, g.id
				""", Map.of("userId", userId, "trackId", trackId),
			(rs, n) -> new TagSummary(rs.getLong("id"), rs.getString("name")));
	}

	public void addTrackTag(Long userId, Long trackId, Long tagId) {
		jdbc.update("""
				INSERT INTO track_tags (user_id, track_id, tag_id) VALUES (:userId, :trackId, :tagId)
				ON CONFLICT DO NOTHING
				""", Map.of("userId", userId, "trackId", trackId, "tagId", tagId));
	}

	public void removeTrackTag(Long userId, Long trackId, Long tagId) {
		jdbc.update("DELETE FROM track_tags WHERE user_id = :userId AND track_id = :trackId AND tag_id = :tagId",
			Map.of("userId", userId, "trackId", trackId, "tagId", tagId));
	}

	public List<TagSummary> findTags(List<Long> tagIds) {
		if (tagIds.isEmpty()) {
			return List.of();
		}
		Map<Long, TagSummary> byId = new java.util.HashMap<>();
		jdbc.query("SELECT id, name FROM tags WHERE id IN (:ids)", Map.of("ids", tagIds),
			(org.springframework.jdbc.core.RowCallbackHandler)rs -> byId.put(rs.getLong("id"),
				new TagSummary(rs.getLong("id"), rs.getString("name"))));
		return tagIds.stream().map(byId::get).toList();
	}

	/** 곡의 대표 장르 (track_genres.is_primary). 없으면 empty */
	public Optional<Long> findPrimaryGenreId(Long trackId) {
		return jdbc.query("SELECT genre_id FROM track_genres WHERE track_id = :trackId AND is_primary = true",
			Map.of("trackId", trackId), (rs, n) -> rs.getLong("genre_id")).stream().findFirst();
	}

	/**
	 * 이 사용자가 (장르 안에서) 이 태그를 단 곡 수.
	 * user_count(이 태그를 쓴 사람 수)를 바꿀지 판단할 때 쓴다: 0 → 1이 되면 +1, 1 → 0이 되면 -1
	 * @param genreId null이면 전체 장르
	 */
	public int countUserUses(Long userId, Long tagId, Long genreId) {
		Integer count = jdbc.queryForObject("""
				SELECT count(*) FROM track_tags tt
				WHERE tt.user_id = :userId AND tt.tag_id = :tagId
				  AND (CAST(:genreId AS BIGINT) IS NULL OR EXISTS (
				        SELECT 1 FROM track_genres g WHERE g.track_id = tt.track_id AND g.genre_id = :genreId AND g.is_primary))
				""",
			new MapSqlParameterSource().addValue("userId", userId).addValue("tagId", tagId).addValue("genreId", genreId),
			Integer.class);
		return count == null ? 0 : count;
	}

	/**
	 * 태그 통계 증감 (genreId null = 전체 장르 행). 행이 없으면 만든다.
	 * UNIQUE NULLS NOT DISTINCT (tag_id, genre_id)라 전체 행(NULL)도 ON CONFLICT로 찾는다
	 */
	public void applyStats(Long tagId, Long genreId, int useDiff, int userDiff) {
		jdbc.update("""
				INSERT INTO tag_stats (tag_id, genre_id, use_count, user_count, last_used_at)
				VALUES (:tagId, :genreId, GREATEST(:useDiff, 0), GREATEST(:userDiff, 0), now())
				ON CONFLICT (tag_id, genre_id) DO UPDATE SET
					use_count    = GREATEST(tag_stats.use_count + :useDiff, 0),
					user_count   = GREATEST(tag_stats.user_count + :userDiff, 0),
					last_used_at = CASE WHEN :useDiff > 0 THEN now() ELSE tag_stats.last_used_at END,
					updated_at   = now()
				""",
			new MapSqlParameterSource().addValue("tagId", tagId).addValue("genreId", genreId)
				.addValue("useDiff", useDiff).addValue("userDiff", userDiff));
	}
}
