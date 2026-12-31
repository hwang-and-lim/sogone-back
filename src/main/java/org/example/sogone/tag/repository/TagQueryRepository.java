package org.example.sogone.tag.repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.tag.dto.TagChip;
import org.example.sogone.tag.dto.TagTrackItem;
import org.example.sogone.tag.dto.TopTag;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 태그 조회 (추천 칩·자동완성·태그의 곡).
 * 다른 태그에 묶인 태그(canonical_tag_id)는 항상 대표 태그로 바꿔서 센다: COALESCE(canonical_tag_id, id)
 */
@Repository
@RequiredArgsConstructor
public class TagQueryRepository {
	/** 칩에 나올 수 있는 태그: 활성 + 칩 노출 + 대표(묶이지 않음) + 공식이거나 다른 태그가 묶여 있는 대표 태그 */
	private static final String CHIP_ELIGIBLE = """
		g.status = 'ACTIVE' AND g.show_in_chips AND g.canonical_tag_id IS NULL
		AND (g.is_official OR EXISTS (SELECT 1 FROM tags m WHERE m.canonical_tag_id = g.id))
		""";

	private final NamedParameterJdbcTemplate jdbc;

	/** 칩 후보 1: 다른 사람들이 이 곡에 많이 단 태그 */
	public List<Long> topTagIdsOnTrack(Long trackId, Long excludeUserId, int limit) {
		return jdbc.queryForList("""
				SELECT COALESCE(g.canonical_tag_id, g.id) AS tag_id
				FROM track_tags tt JOIN tags g ON g.id = tt.tag_id
				WHERE tt.track_id = :trackId AND tt.user_id <> :userId
				GROUP BY 1 ORDER BY count(*) DESC, 1 LIMIT :limit
				""", Map.of("trackId", trackId, "userId", excludeUserId, "limit", limit), Long.class);
	}

	/**
	 * 곡에 많이 붙은 태그: 단 사람 수 많은 순. 자유 태그도 나오고, 묶인 태그는 대표 태그로 센다.
	 * 나만 보기·가려진 리뷰의 태그는 다른 사람에게 보이면 안 되므로 세지 않는다
	 */
	public List<TopTag> findTopTags(Long trackId, int limit) {
		return jdbc.query("""
				SELECT c.id, c.name, count(DISTINCT tt.user_id) AS users
				FROM track_tags tt
				JOIN track_ratings r ON r.user_id = tt.user_id AND r.track_id = tt.track_id
				                    AND r.is_public = true AND r.review_status = 'NORMAL'
				JOIN tags g ON g.id = tt.tag_id AND g.status = 'ACTIVE'
				JOIN tags c ON c.id = COALESCE(g.canonical_tag_id, g.id) AND c.status = 'ACTIVE'
				WHERE tt.track_id = :trackId
				GROUP BY c.id, c.name
				ORDER BY users DESC, c.id
				LIMIT :limit
				""", Map.of("trackId", trackId, "limit", limit),
			(rs, n) -> new TopTag(rs.getLong("id"), rs.getString("name"), rs.getInt("users")));
	}

	/** 칩 후보 2: 이 장르에서 자주 쓰인 태그 (tag_stats 장르 행) */
	public List<Long> topTagIdsInGenre(Long genreId, int limit) {
		return jdbc.queryForList("""
				SELECT COALESCE(g.canonical_tag_id, g.id) AS tag_id
				FROM tag_stats s JOIN tags g ON g.id = s.tag_id
				WHERE s.genre_id = :genreId
				GROUP BY 1 ORDER BY sum(s.use_count) DESC, 1 LIMIT :limit
				""", Map.of("genreId", genreId, "limit", limit), Long.class);
	}

	/** 칩 후보 3: 내가 자주 쓰는 태그 */
	public List<Long> topTagIdsOfUser(Long userId, int limit) {
		return jdbc.queryForList("""
				SELECT COALESCE(g.canonical_tag_id, g.id) AS tag_id
				FROM track_tags tt JOIN tags g ON g.id = tt.tag_id
				WHERE tt.user_id = :userId
				GROUP BY 1 ORDER BY count(*) DESC, 1 LIMIT :limit
				""", Map.of("userId", userId, "limit", limit), Long.class);
	}

	/** 칩 후보 4: 칩에 나올 수 있는 공식 태그. 전체 사용 수(묶인 태그 포함) 많은 순, 같으면 id 순 */
	public List<Long> topOfficialTagIds(int limit) {
		return jdbc.queryForList("""
				SELECT g.id FROM tags g
				LEFT JOIN (
				    SELECT COALESCE(m.canonical_tag_id, m.id) AS tag_id, sum(s.use_count) AS uses
				    FROM tag_stats s JOIN tags m ON m.id = s.tag_id
				    WHERE s.genre_id IS NULL
				    GROUP BY 1
				) u ON u.tag_id = g.id
				WHERE g.is_official AND""" + " " + CHIP_ELIGIBLE + """
				ORDER BY COALESCE(u.uses, 0) DESC, g.id
				LIMIT :limit
				""", Map.of("limit", limit), Long.class);
	}

	/** 후보 중 칩에 나올 수 있는 태그만 id → 칩 */
	public Map<Long, TagChip> findChipEligible(Collection<Long> tagIds) {
		Map<Long, TagChip> result = new HashMap<>();
		if (tagIds.isEmpty()) {
			return result;
		}
		jdbc.query("SELECT g.id, g.name, g.category FROM tags g WHERE g.id IN (:ids) AND " + CHIP_ELIGIBLE,
			Map.of("ids", tagIds),
			(RowCallbackHandler)rs -> result.put(rs.getLong("id"),
				new TagChip(rs.getLong("id"), rs.getString("name"), rs.getString("category"))));
		return result;
	}

	/**
	 * 자동완성: 이름이 q로 시작하는 태그 (자유 태그 포함), 대표 태그로 바꿔 한 번씩, 사용 수 많은 순
	 * @param prefixPattern 이미 LIKE 이스케이프한 "q%"
	 */
	public List<TagChip> autocomplete(String prefixPattern, int limit) {
		return jdbc.query("""
				SELECT c.id, c.name, c.category, max(COALESCE(s.use_count, 0)) AS uses
				FROM tags g
				JOIN tags c ON c.id = COALESCE(g.canonical_tag_id, g.id)
				LEFT JOIN tag_stats s ON s.tag_id = g.id AND s.genre_id IS NULL
				WHERE g.name LIKE :prefix ESCAPE '\\' AND g.status = 'ACTIVE' AND c.status = 'ACTIVE'
				GROUP BY c.id, c.name, c.category
				ORDER BY uses DESC, c.name
				LIMIT :limit
				""",
			Map.of("prefix", prefixPattern, "limit", limit),
			(rs, n) -> new TagChip(rs.getLong("id"), rs.getString("name"), rs.getString("category")));
	}

	/** 활성 태그 (숨김·은퇴 태그면 empty) */
	public Optional<TagChip> findActiveTag(Long tagId) {
		return jdbc.query("SELECT id, name, category FROM tags WHERE id = :id AND status = 'ACTIVE'",
			Map.of("id", tagId),
			(rs, n) -> new TagChip(rs.getLong("id"), rs.getString("name"), rs.getString("category")))
			.stream().findFirst();
	}

	/** 태그(+이 태그로 묶인 태그)가 달린 곡: 단 사람 수 많은 순, 같으면 평가 수 */
	public List<TagTrackItem> findTagTracks(Long tagId, int limit, long offset) {
		return jdbc.query("""
				SELECT t.apple_id, t.title, t.artist_display_name, t.preview_url, t.available,
				       a.title AS album_title, a.artwork_url,
				       COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.rating_sum, 0) AS rating_sum,
				       x.tag_count
				FROM (
				    SELECT tt.track_id, count(DISTINCT tt.user_id) AS tag_count
				    FROM track_tags tt JOIN tags g ON g.id = tt.tag_id
				    WHERE g.id = :tagId OR g.canonical_tag_id = :tagId
				    GROUP BY tt.track_id
				) x
				JOIN tracks t ON t.id = x.track_id
				JOIN albums a ON a.id = t.album_id
				LEFT JOIN track_stats s ON s.track_id = t.id
				ORDER BY x.tag_count DESC, COALESCE(s.rating_count, 0) DESC, t.id DESC
				LIMIT :limit OFFSET :offset
				""",
			new MapSqlParameterSource().addValue("tagId", tagId).addValue("limit", limit).addValue("offset", offset),
			(rs, n) -> new TagTrackItem(
				new TrackCard.Track(rs.getString("apple_id"), rs.getString("title"), rs.getString("artist_display_name"),
					rs.getString("album_title"), rs.getString("artwork_url"),
					rs.getBoolean("available") ? rs.getString("preview_url") : null),
				RatingSummary.of(rs.getInt("rating_count"), rs.getLong("rating_sum")),
				rs.getInt("tag_count")));
	}

	public long countTagTracks(Long tagId) {
		Long count = jdbc.queryForObject("""
				SELECT count(DISTINCT tt.track_id) FROM track_tags tt JOIN tags g ON g.id = tt.tag_id
				WHERE g.id = :tagId OR g.canonical_tag_id = :tagId
				""", Map.of("tagId", tagId), Long.class);
		return count == null ? 0 : count;
	}
}
