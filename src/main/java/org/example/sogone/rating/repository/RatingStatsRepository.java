package org.example.sogone.rating.repository;

import java.sql.Array;
import java.util.Map;
import java.util.StringJoiner;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 평가 통계 갱신 (track_stats, album_stats, artist_stats, user_stats, track_weekly_stats).
 * API 문서 6-1: 처음엔 outbox 대신 평가와 같은 트랜잭션에서 통계를 바로 고친다.
 * 히스토그램(INT[])은 행을 잠그고(FOR UPDATE) 읽어 자바에서 더한 뒤 통째로 쓴다 → 동시 평가에도 값이 어긋나지 않는다
 */
@Repository
@RequiredArgsConstructor
public class RatingStatsRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public void applyTrack(Long trackId, StatsDelta delta) {
		applyHistogramStats("track_stats", "track_id", trackId, delta);
	}

	public void applyAlbum(Long albumId, StatsDelta delta) {
		applyHistogramStats("album_stats", "album_id", albumId, delta);
	}

	/** 곡의 참여 아티스트들(track_artists)에 평가 수·합계를 더한다 */
	public void applyArtistsOfTrack(Long trackId, StatsDelta delta) {
		if (delta.countDiff() == 0 && delta.sumDiff() == 0) {
			return;
		}
		jdbc.update("""
				INSERT INTO artist_stats (artist_id, rating_count, rating_sum)
				SELECT ta.artist_id, GREATEST(:countDiff, 0), GREATEST(:sumDiff, 0)
				FROM track_artists ta WHERE ta.track_id = :trackId
				ON CONFLICT (artist_id) DO UPDATE SET
					rating_count = GREATEST(artist_stats.rating_count + :countDiff, 0),
					rating_sum   = GREATEST(artist_stats.rating_sum + :sumDiff, 0),
					updated_at   = now()
				""",
			Map.of("trackId", trackId, "countDiff", delta.countDiff(), "sumDiff", delta.sumDiff()));
	}

	/**
	 * 사용자 통계. 곡 평가는 rating_count·rating_sum, 앨범 평가는 album_rating_count에 센다
	 * @param album 앨범 평가면 true
	 */
	public void applyUser(Long userId, StatsDelta delta, boolean album) {
		if (delta.isEmpty()) {
			return;
		}
		int trackCount = album ? 0 : delta.countDiff();
		int trackSum = album ? 0 : delta.sumDiff();
		int albumCount = album ? delta.countDiff() : 0;
		jdbc.update("""
				INSERT INTO user_stats (user_id, rating_count, rating_sum, album_rating_count, review_count)
				VALUES (:userId, GREATEST(:count, 0), GREATEST(:sum, 0), GREATEST(:albumCount, 0), GREATEST(:review, 0))
				ON CONFLICT (user_id) DO UPDATE SET
					rating_count       = GREATEST(user_stats.rating_count + :count, 0),
					rating_sum         = GREATEST(user_stats.rating_sum + :sum, 0),
					album_rating_count = GREATEST(user_stats.album_rating_count + :albumCount, 0),
					review_count       = GREATEST(user_stats.review_count + :review, 0),
					updated_at         = now()
				""",
			new MapSqlParameterSource()
				.addValue("userId", userId).addValue("count", trackCount).addValue("sum", trackSum)
				.addValue("albumCount", albumCount).addValue("review", delta.reviewDiff()));
	}

	/** 이번 주(월요일 시작) 평가 수·합계 (주간 차트·장르 인기순) */
	public void applyWeekly(Long trackId, int countDiff, int sumDiff) {
		if (countDiff == 0 && sumDiff == 0) {
			return;
		}
		jdbc.update("""
				INSERT INTO track_weekly_stats (track_id, rating_count, rating_sum)
				VALUES (:trackId, GREATEST(:countDiff, 0), GREATEST(:sumDiff, 0))
				ON CONFLICT (week_start, track_id) DO UPDATE SET
					rating_count = GREATEST(track_weekly_stats.rating_count + :countDiff, 0),
					rating_sum   = GREATEST(track_weekly_stats.rating_sum + :sumDiff, 0)
				""",
			Map.of("trackId", trackId, "countDiff", countDiff, "sumDiff", sumDiff));
	}

	/** 평가가 이번 주에 만들어졌는지 (주간 통계에서 빼거나 고칠 대상인지) */
	public boolean isThisWeek(java.time.Instant createdAt) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT CAST(:createdAt AS timestamptz) >= date_trunc('week', now())",
			Map.of("createdAt", java.sql.Timestamp.from(createdAt)), Boolean.class));
	}

	// table·keyColumn은 이 클래스 안의 상수만 넘기므로 SQL에 이어 붙여도 안전하다
	private void applyHistogramStats(String table, String keyColumn, Long id, StatsDelta delta) {
		if (delta.isEmpty()) {
			return;
		}
		Map<String, Object> key = Map.of("id", id);
		jdbc.update("INSERT INTO " + table + " (" + keyColumn + ", rating_hist) VALUES (:id, array_fill(0, ARRAY[10])) "
			+ "ON CONFLICT (" + keyColumn + ") DO NOTHING", key);

		Integer[] current = jdbc.queryForObject(
			"SELECT rating_hist FROM " + table + " WHERE " + keyColumn + " = :id FOR UPDATE", key,
			(rs, rowNum) -> {
				Array array = rs.getArray("rating_hist");
				return array == null ? null : (Integer[])array.getArray();
			});

		StringJoiner hist = new StringJoiner(",", "{", "}");
		for (int i = 0; i < 10; i++) {
			int before = (current != null && i < current.length && current[i] != null) ? current[i] : 0;
			hist.add(String.valueOf(Math.max(before + delta.histDiff()[i], 0)));
		}

		jdbc.update("UPDATE " + table + " SET "
				+ "rating_count = GREATEST(rating_count + :countDiff, 0), "
				+ "rating_sum = GREATEST(rating_sum + :sumDiff, 0), "
				+ "review_count = GREATEST(review_count + :reviewDiff, 0), "
				+ "rating_hist = CAST(:hist AS int[]), "
				+ "updated_at = now() "
				+ "WHERE " + keyColumn + " = :id",
			new MapSqlParameterSource()
				.addValue("id", id)
				.addValue("countDiff", delta.countDiff())
				.addValue("sumDiff", delta.sumDiff())
				.addValue("reviewDiff", delta.reviewDiff())
				.addValue("hist", hist.toString()));
	}
}
