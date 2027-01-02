package org.example.sogone.taste.repository;

import java.util.List;
import java.util.Map;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.taste.TasteWeights;
import org.example.sogone.taste.dto.SimilarTrackItem;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 곡 유사도 (similar_tracks) 계산·조회 */
@Repository
@RequiredArgsConstructor
public class SimilarTrackRepository {
	public static final String CONTENT = "CONTENT";
	public static final String CF = "CF";
	/** 비슷한 곡이 한 아티스트로 채워지지 않게 먼저 넣는 수 */
	private static final int SAME_ARTIST_FIRST = 3;

	/** 평가가 있고 재생 가능한 곡 (반주 버전 제외) */
	private static final String TARGETS = """
		SELECT s.track_id FROM track_stats s JOIN tracks t ON t.id = s.track_id AND t.available AND NOT t.instrumental
		WHERE s.rating_count > 0""";

	private final NamedParameterJdbcTemplate jdbc;

	/**
	 * 내용 기반 유사도: 장르·아티스트·태그·연대 특성 벡터의 코사인 유사도, 곡마다 상위 50개.
	 * 기존 CONTENT 결과는 지우고 새로 넣는다 (호출하는 쪽 트랜잭션 안에서)
	 * @return 저장한 쌍 수
	 */
	public int rebuildContent() {
		jdbc.update("DELETE FROM similar_tracks WHERE source = :source", Map.of("source", CONTENT));
		String features = TasteProfileRepository.FEATURES.formatted(TasteWeights.PRIMARY_GENRE,
			TasteWeights.SUB_GENRE, TARGETS);
		return jdbc.update("""
				WITH raw AS (
				""" + features + """
				),
				f AS (
				    SELECT track_id, dim || ':' || key AS key,
				           weight * CASE dim WHEN 'genre' THEN :genre WHEN 'artist' THEN :artist
				                             WHEN 'tag' THEN :tag ELSE :decade END AS w
				    FROM raw
				),
				norms AS (SELECT track_id, sqrt(sum(w * w)) AS n FROM f GROUP BY track_id),
				pairs AS (
				    SELECT a.track_id, b.track_id AS similar_track_id, sum(a.w * b.w) AS dot
				    FROM f a JOIN f b ON b.key = a.key AND b.track_id <> a.track_id
				    GROUP BY a.track_id, b.track_id
				),
				scored AS (
				    SELECT p.track_id, p.similar_track_id, p.dot / (na.n * nb.n) AS sim
				    FROM pairs p
				    JOIN norms na ON na.track_id = p.track_id
				    JOIN norms nb ON nb.track_id = p.similar_track_id
				),
				ranked AS (
				    SELECT *, row_number() OVER (PARTITION BY track_id ORDER BY sim DESC, similar_track_id) AS rn
				    FROM scored WHERE sim >= :minSim
				)
				INSERT INTO similar_tracks (source, track_id, similar_track_id, similarity, computed_at)
				SELECT :source, track_id, similar_track_id, sim, now() FROM ranked WHERE rn <= :top
				""",
			new MapSqlParameterSource("source", CONTENT)
				.addValue("genre", TasteWeights.SIM_GENRE).addValue("artist", TasteWeights.SIM_ARTIST)
				.addValue("tag", TasteWeights.SIM_TAG).addValue("decade", TasteWeights.SIM_DECADE)
				.addValue("minSim", TasteWeights.CONTENT_MIN_SIMILARITY).addValue("top", TasteWeights.SIMILAR_TOP));
	}

	/**
	 * 협업 필터링: 두 곡을 함께 높게(★3.5 이상) 평가한 사람 수 / √(각 곡을 높게 평가한 사람 수 곱).
	 * 함께 평가한 사람이 minCommonUsers 이상인 쌍만, 곡마다 상위 50개
	 * @return 저장한 쌍 수
	 */
	public int rebuildCf(int minCommonUsers) {
		jdbc.update("DELETE FROM similar_tracks WHERE source = :source", Map.of("source", CF));
		return jdbc.update("""
				WITH liked AS (
				    SELECT r.user_id, r.track_id FROM track_ratings r
				    JOIN users u ON u.id = r.user_id AND u.status <> 'DELETED' AND u.deleted_at IS NULL
				    JOIN tracks t ON t.id = r.track_id AND t.available
				    WHERE r.score >= :likeScore
				),
				counts AS (SELECT track_id, count(*) AS c FROM liked GROUP BY track_id),
				pairs AS (
				    SELECT a.track_id, b.track_id AS similar_track_id, count(*) AS co
				    FROM liked a JOIN liked b ON b.user_id = a.user_id AND b.track_id <> a.track_id
				    GROUP BY a.track_id, b.track_id
				    HAVING count(*) >= :minCommon
				),
				ranked AS (
				    SELECT p.track_id, p.similar_track_id, p.co / sqrt(ca.c * cb.c) AS sim,
				           row_number() OVER (PARTITION BY p.track_id
				                              ORDER BY p.co / sqrt(ca.c * cb.c) DESC, p.similar_track_id) AS rn
				    FROM pairs p
				    JOIN counts ca ON ca.track_id = p.track_id
				    JOIN counts cb ON cb.track_id = p.similar_track_id
				)
				INSERT INTO similar_tracks (source, track_id, similar_track_id, similarity, computed_at)
				SELECT :source, track_id, similar_track_id, sim, now() FROM ranked WHERE rn <= :top
				""",
			new MapSqlParameterSource("source", CF).addValue("likeScore", TasteWeights.CF_LIKE_SCORE)
				.addValue("minCommon", minCommonUsers).addValue("top", TasteWeights.SIMILAR_TOP));
	}

	public long countRatings() {
		Long count = jdbc.queryForObject("SELECT count(*) FROM track_ratings", Map.of(), Long.class);
		return count == null ? 0 : count;
	}

	/**
	 * 비슷한 곡. 앞에서부터 채우고 같은 곡은 앞쪽 하나만 남긴다
	 * 0. CF  1. CONTENT  2. 같은 아티스트 3곡까지  3. 대표 장르가 같은 곡  4. 같은 아티스트의 나머지
	 * 2~4는 평가가 없어 계산 결과가 없는 곡을 위한 것으로, 발매일이 가까운 순이다
	 */
	public List<SimilarTrackItem> findSimilar(String appleId, int size) {
		return jdbc.query("""
				WITH src AS (
				    SELECT id, title, artist_display_name, release_date FROM tracks WHERE apple_id = :appleId
				),
				same_artist AS (
				    SELECT DISTINCT o.track_id FROM src
				    JOIN track_artists mine ON mine.track_id = src.id
				    JOIN track_artists o ON o.artist_id = mine.artist_id
				),
				same_genre AS (
				    SELECT DISTINCT o.track_id FROM src
				    JOIN track_genres mine ON mine.track_id = src.id AND mine.is_primary
				    JOIN genres g ON g.id = mine.genre_id AND g.slug <> 'etc'   -- 기타는 서로 다른 음악이 섞여 있다
				    JOIN track_genres o ON o.genre_id = mine.genre_id AND o.is_primary
				),
				filler AS (
				    SELECT t.id, abs(t.release_date - src.release_date) AS gap, c.artist,
				           row_number() OVER (PARTITION BY c.artist
				               ORDER BY abs(t.release_date - src.release_date) NULLS LAST, t.id) AS rn
				    FROM (SELECT track_id, TRUE AS artist FROM same_artist
				          UNION ALL SELECT track_id, FALSE FROM same_genre) c
				    CROSS JOIN src
				    JOIN tracks t ON t.id = c.track_id AND t.id <> src.id AND t.available AND NOT t.instrumental
				    -- 같은 곡의 다른 버전(싱글·앨범)은 뺀다
				    WHERE NOT (lower(t.title) = lower(src.title) AND t.artist_display_name = src.artist_display_name)
				),
				candidates AS (
				    SELECT st.similar_track_id AS id, CASE st.source WHEN 'CF' THEN 0 ELSE 1 END AS priority,
				           -st.similarity::float8 AS ord
				    FROM similar_tracks st JOIN src ON src.id = st.track_id
				    UNION ALL
				    SELECT id, CASE WHEN NOT artist THEN 3 WHEN rn <= :artistFirst THEN 2 ELSE 4 END, gap FROM filler
				)
				SELECT t.apple_id, t.title, t.artist_display_name, t.preview_url,
				       a.title AS album_title, a.artwork_url,
				       COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.rating_sum, 0) AS rating_sum
				FROM (SELECT DISTINCT ON (id) * FROM candidates ORDER BY id, priority, ord) x
				JOIN tracks t ON t.id = x.id AND t.available AND NOT t.instrumental
				JOIN albums a ON a.id = t.album_id
				LEFT JOIN track_stats s ON s.track_id = t.id
				ORDER BY x.priority, x.ord NULLS LAST, t.id
				LIMIT :size
				""",
			Map.of("appleId", appleId, "size", size, "artistFirst", SAME_ARTIST_FIRST),
			(rs, n) -> new SimilarTrackItem(
				new TrackCard.Track(rs.getString("apple_id"), rs.getString("title"), rs.getString("artist_display_name"),
					rs.getString("album_title"), rs.getString("artwork_url"), rs.getString("preview_url")),
				RatingSummary.of(rs.getInt("rating_count"), rs.getLong("rating_sum"))));
	}
}
