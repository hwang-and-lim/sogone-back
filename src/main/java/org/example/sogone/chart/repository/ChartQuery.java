package org.example.sogone.chart.repository;

import java.sql.Types;
import java.time.LocalDate;
import java.util.List;

import org.example.sogone.chart.dto.NewReleaseResponse;
import org.example.sogone.chart.dto.WeeklyChartResponse;
import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 차트 조회. 장르 조건은 그 장르와 하위 장르 (곡은 대표 장르, 앨범은 primary_genre_id 기준).
 * 주의 시작은 통계를 쌓을 때와 같은 date_trunc('week', now())
 */
@Repository
@RequiredArgsConstructor
public class ChartQuery {
	public static final int NEW_RELEASE_DAYS = 90;
	public static final int NEW_RELEASE_MIN_RATINGS = 5;

	/** :genreId가 null이면 조건 없음 */
	private static final String GENRE_IDS = """
		SELECT g.id FROM genres g WHERE g.id = :genreId OR g.parent_id = :genreId""";

	private final NamedParameterJdbcTemplate jdbc;

	public LocalDate currentWeekStart() {
		return jdbc.queryForObject("SELECT date_trunc('week', now())::date", new MapSqlParameterSource(),
			LocalDate.class);
	}

	public List<WeeklyChartResponse.Item> weekly(Long genreId, int size) {
		String genre = genreId == null ? "" : """
			AND EXISTS (SELECT 1 FROM track_genres tg WHERE tg.track_id = t.id AND tg.is_primary
			            AND tg.genre_id IN (""" + GENRE_IDS + "))\n";
		List<Row> rows = jdbc.query("""
				SELECT t.apple_id, t.title, t.artist_display_name, t.preview_url,
				       a.title AS album_title, a.artwork_url, w.rating_count AS weekly_count,
				       COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.rating_sum, 0) AS rating_sum
				FROM track_weekly_stats w
				JOIN tracks t ON t.id = w.track_id AND t.available
				JOIN albums a ON a.id = t.album_id
				LEFT JOIN track_stats s ON s.track_id = t.id
				WHERE w.week_start = date_trunc('week', now())::date AND w.rating_count > 0
				""" + genre + """
				ORDER BY w.rating_count DESC, COALESCE(s.rating_count, 0) DESC, t.id DESC
				LIMIT :size
				""", params(genreId, size),
			(rs, n) -> new Row(new TrackCard.Track(rs.getString("apple_id"), rs.getString("title"),
				rs.getString("artist_display_name"), rs.getString("album_title"), rs.getString("artwork_url"),
				rs.getString("preview_url")), rs.getInt("weekly_count"),
				RatingSummary.of(rs.getInt("rating_count"), rs.getLong("rating_sum"))));
		return java.util.stream.IntStream.range(0, rows.size())
			.mapToObj(i -> new WeeklyChartResponse.Item(i + 1, rows.get(i).track, rows.get(i).weekly, rows.get(i).rating))
			.toList();
	}

	private record Row(TrackCard.Track track, int weekly, RatingSummary rating) {
	}

	public List<NewReleaseResponse.Item> newReleases(Long genreId, int size) {
		String genre = genreId == null ? "" : "AND a.primary_genre_id IN (" + GENRE_IDS + ")\n";
		return jdbc.query("""
				SELECT a.apple_id, a.title, a.artist_display_name, a.release_date, a.artwork_url,
				       s.rating_count, s.rating_sum
				FROM albums a JOIN album_stats s ON s.album_id = a.id
				WHERE a.available AND a.release_date BETWEEN CURRENT_DATE - :days AND CURRENT_DATE
				  AND s.rating_count >= :minRatings
				""" + genre + """
				ORDER BY s.rating_sum::float8 / s.rating_count DESC, s.rating_count DESC, a.id DESC
				LIMIT :size
				""", params(genreId, size).addValue("days", NEW_RELEASE_DAYS)
				.addValue("minRatings", NEW_RELEASE_MIN_RATINGS),
			(rs, n) -> new NewReleaseResponse.Item(
				new NewReleaseResponse.Album(rs.getString("apple_id"), rs.getString("title"),
					rs.getString("artist_display_name"), rs.getObject("release_date", LocalDate.class),
					rs.getString("artwork_url")),
				RatingSummary.of(rs.getInt("rating_count"), rs.getLong("rating_sum"))));
	}

	private static MapSqlParameterSource params(Long genreId, int size) {
		return new MapSqlParameterSource().addValue("genreId", genreId, Types.BIGINT).addValue("size", size);
	}
}
