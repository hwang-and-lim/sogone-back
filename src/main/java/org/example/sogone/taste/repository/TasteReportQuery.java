package org.example.sogone.taste.repository;

import java.util.List;
import java.util.Map;

import org.example.sogone.taste.dto.TasteReportResponse;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 취향 리포트 집계 (내 곡 평가 기준) */
@Repository
@RequiredArgsConstructor
public class TasteReportQuery {
	private final NamedParameterJdbcTemplate jdbc;

	public record Counted<T>(T item, int count) {
	}

	public int countRatings(Long userId) {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM track_ratings WHERE user_id = :userId",
			Map.of("userId", userId), Integer.class);
		return count == null ? 0 : count;
	}

	/** 점수 1~10별 개수 (길이 10) */
	public int[] histogram(Long userId) {
		int[] histogram = new int[10];
		jdbc.query("SELECT score, count(*) AS c FROM track_ratings WHERE user_id = :userId GROUP BY score",
			Map.of("userId", userId), rs -> {
				histogram[rs.getInt("score") - 1] = rs.getInt("c");
			});
		return histogram;
	}

	/** 전체 평가 평균 (1~10). 평가가 없으면 null */
	public Double globalAverage() {
		return jdbc.queryForObject("""
				SELECT sum(rating_sum)::float8 / NULLIF(sum(rating_count), 0) FROM track_stats
				""", Map.of(), Double.class);
	}

	/** 대표 장르(하위 장르는 상위로 묶음)별 내 평가 수, 많은 순 */
	public List<Counted<TasteReportResponse.Genre>> genres(Long userId, int limit) {
		return jdbc.query("""
				SELECT p.id, p.name, count(*) AS c
				FROM track_ratings r
				JOIN track_genres tg ON tg.track_id = r.track_id AND tg.is_primary
				JOIN genres g ON g.id = tg.genre_id
				JOIN genres p ON p.id = COALESCE(g.parent_id, g.id)
				WHERE r.user_id = :userId
				GROUP BY p.id, p.name
				ORDER BY c DESC, p.id
				LIMIT :limit
				""", Map.of("userId", userId, "limit", limit),
			(rs, n) -> new Counted<>(new TasteReportResponse.Genre(rs.getLong("id"), rs.getString("name")),
				rs.getInt("c")));
	}

	/** 발매 연대별 내 평가 수 (발매일 있는 곡만), 연대 순 */
	public List<Counted<Integer>> decades(Long userId) {
		return jdbc.query("""
				SELECT (extract(YEAR FROM t.release_date)::int / 10) * 10 AS decade, count(*) AS c
				FROM track_ratings r JOIN tracks t ON t.id = r.track_id
				WHERE r.user_id = :userId AND t.release_date IS NOT NULL
				GROUP BY 1 ORDER BY 1
				""", Map.of("userId", userId), (rs, n) -> new Counted<>(rs.getInt("decade"), rs.getInt("c")));
	}

	/** 내가 단 태그(대표 태그로 묶음)별 곡 수 */
	public List<Counted<TasteReportResponse.Tag>> tags(Long userId, int limit) {
		return jdbc.query("""
				SELECT c.id, c.name, count(DISTINCT tt.track_id) AS cnt
				FROM track_tags tt
				JOIN tags g ON g.id = tt.tag_id
				JOIN tags c ON c.id = COALESCE(g.canonical_tag_id, g.id) AND c.status = 'ACTIVE'
				WHERE tt.user_id = :userId
				GROUP BY c.id, c.name
				ORDER BY cnt DESC, c.id
				LIMIT :limit
				""", Map.of("userId", userId, "limit", limit),
			(rs, n) -> new Counted<>(new TasteReportResponse.Tag(rs.getLong("id"), rs.getString("name")),
				rs.getInt("cnt")));
	}

	/** 많이 평가한 아티스트 (같으면 평균 높은 순) */
	public List<TasteReportResponse.ArtistStat> artists(Long userId, int limit) {
		return jdbc.query("""
				SELECT a.apple_id, a.name, a.artwork_url, count(*) AS c, avg(r.score) AS avg_score
				FROM track_ratings r
				JOIN track_artists ta ON ta.track_id = r.track_id
				JOIN artists a ON a.id = ta.artist_id
				WHERE r.user_id = :userId
				GROUP BY a.id, a.apple_id, a.name, a.artwork_url
				ORDER BY c DESC, avg_score DESC, a.id
				LIMIT :limit
				""", Map.of("userId", userId, "limit", limit),
			(rs, n) -> new TasteReportResponse.ArtistStat(
				new TasteReportResponse.Artist(rs.getString("apple_id"), rs.getString("name"),
					rs.getString("artwork_url")),
				rs.getInt("c"), Math.round(rs.getDouble("avg_score") / 2 * 10) / 10.0));
	}
}
