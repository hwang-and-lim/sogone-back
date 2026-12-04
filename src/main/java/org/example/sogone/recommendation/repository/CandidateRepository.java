package org.example.sogone.recommendation.repository;

import java.sql.Types;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.recommendation.dto.RecSection;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 추천 후보 (recommendation_candidates) 계산용 후보군 조회·저장, 노출할 곡 뽑기.
 * 평가한 곡·피드백한 곡·들어볼래요에 담은 곡·내려간 곡은 계산할 때도, 뽑을 때도 뺀다
 */
@Repository
@RequiredArgsConstructor
public class CandidateRepository {
	/** t = tracks. :userId 필요 */
	static final String EXCLUDED = """
		t.available
		AND NOT EXISTS (SELECT 1 FROM track_ratings r WHERE r.user_id = :userId AND r.track_id = t.id)
		AND NOT EXISTS (SELECT 1 FROM rec_feedback f WHERE f.user_id = :userId AND f.track_id = t.id)
		AND NOT EXISTS (SELECT 1 FROM wishlist_items w WHERE w.user_id = :userId AND w.track_id = t.id)
		""";

	/** 후보군 한 섹션에 담을 최대 곡 수 */
	static final int POOL_LIMIT = 300;
	/** 반응 없이 이만큼 보여 준 후보는 뺀다 */
	static final int MAX_SHOWN_WITHOUT_ACTION = 3;
	/** 최근 3일 안에 보여 준 후보는 점수를 이만큼 곱한다 */
	static final double RECENT_SHOWN_PENALTY = 0.5;

	private final NamedParameterJdbcTemplate jdbc;

	/**
	 * 후보군 한 곡. sim은 내가 좋아한 곡(또는 기준 곡)과의 유사도 최댓값 (없으면 0)
	 */
	public record PoolRow(Long trackId, String artistName, LocalDate releaseDate, int ratingCount, long ratingSum,
						  double sim) {
	}

	/** 좋아한 곡(★3.5 이상)과 비슷한 곡 + 취향·팔로우 아티스트의 곡 + 취향·즐겨찾는 장르의 곡 */
	public List<PoolRow> forYouPool(Long userId, Collection<Long> artistIds, Collection<Long> genreIds) {
		return pool("""
				liked AS (SELECT track_id FROM track_ratings WHERE user_id = :userId AND score >= 7),
				sim AS (
				    SELECT st.similar_track_id AS track_id, max(st.similarity) AS sim
				    FROM similar_tracks st JOIN liked l ON l.track_id = st.track_id
				    GROUP BY st.similar_track_id
				),
				pool AS (
				    SELECT track_id FROM sim
				    UNION SELECT ta.track_id FROM track_artists ta WHERE ta.artist_id IN (:artistIds)
				    UNION SELECT tg.track_id FROM track_genres tg WHERE tg.genre_id IN (:genreIds)
				)""", params(userId).addValue("artistIds", orNone(artistIds)).addValue("genreIds", orNone(genreIds)));
	}

	/** 기준 곡과 비슷한 곡 */
	public List<PoolRow> similarToPool(Long userId, Long baseTrackId) {
		return pool("""
				sim AS (
				    SELECT similar_track_id AS track_id, max(similarity) AS sim
				    FROM similar_tracks WHERE track_id = :baseTrackId GROUP BY similar_track_id
				),
				pool AS (SELECT track_id FROM sim)""", params(userId).addValue("baseTrackId", baseTrackId));
	}

	/** 장르(+하위 장르)의 곡 */
	public List<PoolRow> genrePool(Long userId, Long genreId) {
		return pool("""
				liked AS (SELECT track_id FROM track_ratings WHERE user_id = :userId AND score >= 7),
				sim AS (
				    SELECT st.similar_track_id AS track_id, max(st.similarity) AS sim
				    FROM similar_tracks st JOIN liked l ON l.track_id = st.track_id
				    GROUP BY st.similar_track_id
				),
				pool AS (
				    SELECT DISTINCT tg.track_id FROM track_genres tg JOIN genres g ON g.id = tg.genre_id
				    WHERE g.id = :genreId OR g.parent_id = :genreId
				)""", params(userId).addValue("genreId", genreId));
	}

	/** 후보군 공통: 제외 조건 → 유사도·품질(베이지안 평균) 높은 순 POOL_LIMIT개 */
	private List<PoolRow> pool(String ctes, MapSqlParameterSource params) {
		return jdbc.query("WITH " + ctes + """

				SELECT t.id, t.artist_display_name, t.release_date,
				       COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.rating_sum, 0) AS rating_sum,
				       COALESCE(sim.sim, 0) AS sim
				FROM pool p
				JOIN tracks t ON t.id = p.track_id
				LEFT JOIN track_stats s ON s.track_id = t.id
				LEFT JOIN sim ON sim.track_id = t.id
				WHERE """ + " " + EXCLUDED + """
				ORDER BY COALESCE(sim.sim, 0) DESC,
				         (30 + COALESCE(s.rating_sum, 0))::float8 / (5 + COALESCE(s.rating_count, 0)) DESC, t.id DESC
				LIMIT :limit
				""", params.addValue("limit", POOL_LIMIT),
			(rs, n) -> new PoolRow(rs.getLong("id"), rs.getString("artist_display_name"),
				rs.getObject("release_date", LocalDate.class), rs.getInt("rating_count"), rs.getLong("rating_sum"),
				rs.getDouble("sim")));
	}

	/** 최근 ★4.5 이상 준 곡 중 비슷한 곡이 계산된 가장 최근 곡 */
	public Optional<BaseRating> findSimilarBase(Long userId) {
		return jdbc.query("""
				SELECT r.track_id, r.score, t.title FROM track_ratings r JOIN tracks t ON t.id = r.track_id
				WHERE r.user_id = :userId AND r.score >= 9
				  AND EXISTS (SELECT 1 FROM similar_tracks st WHERE st.track_id = r.track_id)
				ORDER BY r.updated_at DESC, r.id DESC
				LIMIT 1
				""", params(userId),
			(rs, n) -> new BaseRating(rs.getLong("track_id"), rs.getInt("score"), rs.getString("title")))
			.stream().findFirst();
	}

	public record BaseRating(Long trackId, int score, String title) {
	}

	/** 최근 90일 동안 ★3.5 이상 준 곡의 대표 장르 중 가장 많은 것 (하위 장르는 상위 장르로 묶는다) */
	public Optional<Long> findRecentFavoriteGenre(Long userId) {
		return jdbc.queryForList("""
				SELECT COALESCE(g.parent_id, g.id) AS genre_id
				FROM track_ratings r
				JOIN track_genres tg ON tg.track_id = r.track_id AND tg.is_primary
				JOIN genres g ON g.id = tg.genre_id AND g.is_active
				WHERE r.user_id = :userId AND r.score >= 7 AND r.updated_at >= now() - INTERVAL '90 days'
				GROUP BY COALESCE(g.parent_id, g.id)
				ORDER BY count(*) DESC, max(r.updated_at) DESC
				LIMIT 1
				""", params(userId), Long.class).stream().findFirst();
	}

	public List<Long> findFollowedArtistIds(Long userId) {
		return jdbc.queryForList("SELECT artist_id FROM artist_follows WHERE user_id = :userId", params(userId),
			Long.class);
	}

	/** 즐겨찾는 장르 + 하위 장르 */
	public List<Long> findFavoriteGenreIdsWithChildren(Long userId) {
		return jdbc.queryForList("""
				SELECT DISTINCT c.id FROM user_favorite_genres f
				JOIN genres c ON (c.id = f.genre_id OR c.parent_id = f.genre_id) AND c.is_active
				WHERE f.user_id = :userId
				""", params(userId), Long.class);
	}

	/* ---------- 저장 ---------- */

	public record CandidateRow(RecSection section, Long trackId, double score, String reasonType,
							   Long reasonTrackId, Long reasonGenreId, String reasonText) {
	}

	/** 이번 계산 결과를 넣고(있으면 점수·이유만 갱신, 노출 기록은 유지), 이번 계산에 없는 예전 후보는 지운다 */
	public void replace(Long userId, long batchId, String algorithm, List<CandidateRow> rows) {
		if (!rows.isEmpty()) {
			SqlParameterSource[] batch = rows.stream().map(r -> params(userId)
				.addValue("section", r.section().name()).addValue("trackId", r.trackId())
				.addValue("batchId", batchId).addValue("score", r.score()).addValue("reasonType", r.reasonType())
				.addValue("reasonTrackId", r.reasonTrackId(), Types.BIGINT)
				.addValue("reasonGenreId", r.reasonGenreId(), Types.BIGINT)
				.addValue("reasonText", r.reasonText()).addValue("algorithm", algorithm)).toArray(SqlParameterSource[]::new);
			jdbc.batchUpdate("""
				INSERT INTO recommendation_candidates (user_id, section, track_id, batch_id, score, reason_type,
				                                       reason_track_id, reason_genre_id, reason_text, algorithm)
				VALUES (:userId, :section, :trackId, :batchId, :score, :reasonType,
				        :reasonTrackId, :reasonGenreId, :reasonText, :algorithm)
				ON CONFLICT (user_id, section, track_id) DO UPDATE SET
				    batch_id = EXCLUDED.batch_id, score = EXCLUDED.score, reason_type = EXCLUDED.reason_type,
				    reason_track_id = EXCLUDED.reason_track_id, reason_genre_id = EXCLUDED.reason_genre_id,
				    reason_text = EXCLUDED.reason_text, algorithm = EXCLUDED.algorithm
				""", batch);
		}
		jdbc.update("DELETE FROM recommendation_candidates WHERE user_id = :userId AND batch_id <> :batchId",
			params(userId).addValue("batchId", batchId));
	}

	public boolean hasCandidates(Long userId) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM recommendation_candidates WHERE user_id = :userId)", params(userId),
			Boolean.class));
	}

	/* ---------- 뽑기 ---------- */

	public record Picked(Long candidateId, Long trackId, String reasonText, Long reasonTrackId, Long reasonGenreId,
						 long batchId, String algorithm) {
	}

	/**
	 * 점수 비례 랜덤으로 size곡 (가중 무작위 비복원 추출: random()^(1/점수) 큰 순).
	 * 최근 3일 안에 보여 준 곡은 점수를 낮추고, 반응 없이 3번 보여 준 곡은 뺀다
	 */
	public List<Picked> pick(Long userId, RecSection section, int size, Collection<Long> excludeTrackIds) {
		return jdbc.query("""
				SELECT c.id, c.track_id, c.reason_text, c.reason_track_id, c.reason_genre_id, c.batch_id, c.algorithm
				FROM recommendation_candidates c JOIN tracks t ON t.id = c.track_id
				WHERE c.user_id = :userId AND c.section = :section AND""" + " " + EXCLUDED + """
				  AND NOT (c.shown_count >= :maxShown AND NOT EXISTS (
				      SELECT 1 FROM recommendation_impressions i
				      WHERE i.user_id = c.user_id AND i.track_id = c.track_id AND i.action IS NOT NULL))
				  AND c.track_id NOT IN (:exclude)
				ORDER BY power(random(), 1.0 / greatest(c.score * CASE WHEN c.last_shown_at > now() - INTERVAL '3 days'
				                                                       THEN :penalty ELSE 1 END, 0.0001)) DESC
				LIMIT :size
				""",
			params(userId).addValue("section", section.name()).addValue("maxShown", MAX_SHOWN_WITHOUT_ACTION)
				.addValue("penalty", RECENT_SHOWN_PENALTY).addValue("size", size)
				.addValue("exclude", orNone(excludeTrackIds)),
			(rs, n) -> new Picked(rs.getLong("id"), rs.getLong("track_id"), rs.getString("reason_text"),
				(Long)rs.getObject("reason_track_id"), (Long)rs.getObject("reason_genre_id"), rs.getLong("batch_id"),
				rs.getString("algorithm")));
	}

	public void markShown(Collection<Long> candidateIds) {
		if (!candidateIds.isEmpty()) {
			jdbc.update("""
					UPDATE recommendation_candidates SET shown_count = shown_count + 1, last_shown_at = now()
					WHERE id IN (:ids)""", Map.of("ids", candidateIds));
		}
	}

	/** 오늘의 추천용: 세 섹션 후보 중 점수 높은 곡 (최근 7일 안에 오늘의 추천에 나온 곡 제외) */
	public List<Picked> topForDaily(Long userId, int size) {
		return jdbc.query("""
				SELECT * FROM (
				    SELECT DISTINCT ON (c.track_id) c.id, c.track_id, c.reason_text, c.reason_track_id,
				           c.reason_genre_id, c.batch_id, c.algorithm, c.score
				    FROM recommendation_candidates c JOIN tracks t ON t.id = c.track_id
				    WHERE c.user_id = :userId AND""" + " " + EXCLUDED + """
				      AND NOT EXISTS (SELECT 1 FROM daily_picks d WHERE d.user_id = :userId
				                        AND d.track_id = c.track_id AND d.pick_date >= CURRENT_DATE - 7)
				    ORDER BY c.track_id, c.score DESC
				) x
				ORDER BY x.score DESC, x.track_id
				LIMIT :size
				""", params(userId).addValue("size", size),
			(rs, n) -> new Picked(rs.getLong("id"), rs.getLong("track_id"), rs.getString("reason_text"),
				(Long)rs.getObject("reason_track_id"), (Long)rs.getObject("reason_genre_id"), rs.getLong("batch_id"),
				rs.getString("algorithm")));
	}

	/** 후보 계산 대상: 온보딩을 마친 활성 사용자 */
	public List<Long> findOnboardedUsers() {
		return jdbc.queryForList("""
				SELECT id FROM users
				WHERE onboarded_at IS NOT NULL AND status <> 'DELETED' AND deleted_at IS NULL ORDER BY id
				""", Map.of(), Long.class);
	}

	private static MapSqlParameterSource params(Long userId) {
		return new MapSqlParameterSource("userId", userId);
	}

	private static Collection<Long> orNone(Collection<Long> ids) {
		return ids.isEmpty() ? List.of(-1L) : ids;
	}
}
