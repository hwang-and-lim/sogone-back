package org.example.sogone.taste.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.example.sogone.taste.TasteWeights;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 취향 프로필 계산용 신호·곡 특성 조회와 저장 (user_taste_profiles) */
@Repository
@RequiredArgsConstructor
public class TasteProfileRepository {
	/** rec_feedback.type: 추천에서 관심 없어요 */
	public static final String NOT_INTERESTED = "NOT_INTERESTED";

	/**
	 * 곡 특성 (dim, key, weight). :ids 곡만.
	 * 태그는 공식·사용자 태그를 대표 태그로 묶고, 그 곡에서 가장 많이 달린 태그 대비 비율을 쓴다
	 */
	static final String FEATURES = """
		SELECT tg.track_id, 'genre' AS dim, tg.genre_id::text AS key,
		       CASE WHEN tg.is_primary THEN %1$s ELSE %2$s END AS weight
		FROM track_genres tg WHERE tg.track_id IN (%3$s)
		UNION ALL
		SELECT ta.track_id, 'artist', ta.artist_id::text, 1.0
		FROM track_artists ta WHERE ta.track_id IN (%3$s)
		UNION ALL
		SELECT x.track_id, 'tag', x.tag_id::text, x.users::float8 / max(x.users) OVER (PARTITION BY x.track_id)
		FROM (
		    SELECT tt.track_id, COALESCE(g.canonical_tag_id, g.id) AS tag_id, count(DISTINCT tt.user_id) AS users
		    FROM track_tags tt JOIN tags g ON g.id = tt.tag_id AND g.status = 'ACTIVE'
		    WHERE tt.track_id IN (%3$s)
		    GROUP BY tt.track_id, COALESCE(g.canonical_tag_id, g.id)
		) x
		UNION ALL
		SELECT t.id, 'decade', ((extract(YEAR FROM t.release_date)::int / 10) * 10)::text, 1.0
		FROM tracks t WHERE t.id IN (%3$s) AND t.release_date IS NOT NULL
		""";

	private final NamedParameterJdbcTemplate jdbc;

	public record RatingRow(Long trackId, int score, boolean hasReview) {
	}

	public record Signal(Long trackId, double weight) {
	}

	public record Feature(Long trackId, String dim, String key, double weight) {
	}

	public List<RatingRow> findRatings(Long userId) {
		return jdbc.query("""
				SELECT track_id, score, review IS NOT NULL AND btrim(review) <> '' AS has_review
				FROM track_ratings WHERE user_id = :userId
				""", Map.of("userId", userId),
			(rs, n) -> new RatingRow(rs.getLong("track_id"), rs.getInt("score"), rs.getBoolean("has_review")));
	}

	/** 별점 말고 다른 행동 신호 (들어볼래요·관심 없어요·글 좋아요·추천 글 작성) */
	public List<Signal> findBehaviorSignals(Long userId) {
		return jdbc.query("""
				SELECT w.track_id, :wishlist AS weight FROM wishlist_items w
				WHERE w.user_id = :userId
				  AND NOT EXISTS (SELECT 1 FROM track_ratings r WHERE r.user_id = w.user_id AND r.track_id = w.track_id)
				UNION ALL
				SELECT f.track_id, :notInterested FROM rec_feedback f
				WHERE f.user_id = :userId AND f.type = :notInterestedType
				UNION ALL
				SELECT pt.track_id, :postLike FROM post_likes l
				JOIN posts p ON p.id = l.post_id AND p.deleted_at IS NULL AND p.status = 'NORMAL'
				JOIN post_tracks pt ON pt.post_id = p.id AND pt.track_id IS NOT NULL
				WHERE l.user_id = :userId AND p.user_id <> :userId
				UNION ALL
				SELECT pt.track_id, :recommendPost FROM posts p
				JOIN post_tracks pt ON pt.post_id = p.id AND pt.track_id IS NOT NULL
				WHERE p.user_id = :userId AND p.type = 'RECOMMEND' AND p.deleted_at IS NULL
				""",
			new MapSqlParameterSource("userId", userId)
				.addValue("wishlist", TasteWeights.WISHLIST)
				.addValue("notInterested", TasteWeights.NOT_INTERESTED)
				.addValue("notInterestedType", NOT_INTERESTED)
				.addValue("postLike", TasteWeights.POST_LIKE)
				.addValue("recommendPost", TasteWeights.RECOMMEND_POST),
			(rs, n) -> new Signal(rs.getLong("track_id"), rs.getDouble("weight")));
	}

	/** 내가 곡에 단 태그 (대표 태그 기준) */
	public List<String> findOwnTagIds(Long userId) {
		return jdbc.queryForList("""
				SELECT COALESCE(g.canonical_tag_id, g.id)::text
				FROM track_tags tt JOIN tags g ON g.id = tt.tag_id AND g.status = 'ACTIVE'
				WHERE tt.user_id = :userId
				""", Map.of("userId", userId), String.class);
	}

	public List<Feature> findFeatures(Collection<Long> trackIds) {
		if (trackIds.isEmpty()) {
			return List.of();
		}
		return jdbc.query(FEATURES.formatted(TasteWeights.PRIMARY_GENRE, TasteWeights.SUB_GENRE, ":ids"),
			Map.of("ids", trackIds),
			(rs, n) -> new Feature(rs.getLong("track_id"), rs.getString("dim"), rs.getString("key"),
				rs.getDouble("weight")));
	}

	public void upsert(Long userId, String genres, String tags, String artists, String decades, Double avgScore) {
		jdbc.update("""
				INSERT INTO user_taste_profiles
				    (user_id, genre_weights, tag_weights, artist_weights, decade_weights, avg_score, computed_at)
				VALUES (:userId, CAST(:genres AS jsonb), CAST(:tags AS jsonb), CAST(:artists AS jsonb),
				        CAST(:decades AS jsonb), :avgScore, now())
				ON CONFLICT (user_id) DO UPDATE SET
				    genre_weights = EXCLUDED.genre_weights, tag_weights = EXCLUDED.tag_weights,
				    artist_weights = EXCLUDED.artist_weights, decade_weights = EXCLUDED.decade_weights,
				    avg_score = EXCLUDED.avg_score, computed_at = EXCLUDED.computed_at
				""",
			new MapSqlParameterSource("userId", userId).addValue("genres", genres).addValue("tags", tags)
				.addValue("artists", artists).addValue("decades", decades)
				.addValue("avgScore", avgScore, java.sql.Types.NUMERIC));
	}

	/** 저장된 프로필 {genre, tag, artist, decade} JSON. 없으면 empty */
	public java.util.Optional<String> findProfileJson(Long userId) {
		return jdbc.queryForList("""
				SELECT json_build_object('genre', genre_weights, 'tag', tag_weights, 'artist', artist_weights,
				                         'decade', decade_weights)::text
				FROM user_taste_profiles WHERE user_id = :userId
				""", Map.of("userId", userId), String.class).stream().findFirst();
	}

	/** 새벽 배치 대상: 취향 신호가 하나라도 있는 활성 사용자 */
	public List<Long> findUsersWithSignals() {
		return jdbc.queryForList("""
				SELECT u.id FROM users u
				WHERE u.status <> 'DELETED' AND u.deleted_at IS NULL
				  AND (EXISTS (SELECT 1 FROM track_ratings r WHERE r.user_id = u.id)
				    OR EXISTS (SELECT 1 FROM wishlist_items w WHERE w.user_id = u.id)
				    OR EXISTS (SELECT 1 FROM rec_feedback f WHERE f.user_id = u.id)
				    OR EXISTS (SELECT 1 FROM post_likes l WHERE l.user_id = u.id)
				    OR EXISTS (SELECT 1 FROM posts p WHERE p.user_id = u.id AND p.type = 'RECOMMEND'))
				ORDER BY u.id
				""", Map.of(), Long.class);
	}
}
