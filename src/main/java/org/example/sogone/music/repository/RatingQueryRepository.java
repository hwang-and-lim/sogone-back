package org.example.sogone.music.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.music.dto.MyRating;
import org.example.sogone.music.dto.RatingDetail;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 별점 조회 (읽기 전용).
 * - 통계는 집계 테이블(track_stats)에서 읽는다. 평가를 쓰는 기능이 이 테이블을 갱신한다
 * - 평가 엔티티가 아직 없어 JDBC로 직접 읽는다
 */
@Repository
@RequiredArgsConstructor
public class RatingQueryRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** 곡 별점 통계. 통계 행이 없으면(아직 평가 없음) 빈 통계 */
	public RatingDetail findTrackRating(Long trackId) {
		return jdbc.query("""
				SELECT rating_count, rating_sum, rating_hist, review_count
				FROM track_stats
				WHERE track_id = :trackId
				""",
			Map.of("trackId", trackId),
			(rs, rowNum) -> RatingDetail.of(
				rs.getInt("rating_count"),
				rs.getLong("rating_sum"),
				toIntegerArray(rs.getArray("rating_hist")),
				rs.getInt("review_count")))
			.stream().findFirst()
			.orElseGet(RatingDetail::empty);
	}

	/** 내 곡 평가. userId가 null(비로그인)이면 조회하지 않는다 */
	public Optional<MyRating> findMyTrackRating(Long userId, Long trackId) {
		if (userId == null) {
			return Optional.empty();
		}
		return jdbc.query("""
				SELECT id, score, review, is_public
				FROM track_ratings
				WHERE user_id = :userId AND track_id = :trackId
				""",
			Map.of("userId", userId, "trackId", trackId),
			(rs, rowNum) -> new MyRating(
				rs.getLong("id"),
				rs.getInt("score"),
				rs.getString("review"),
				rs.getBoolean("is_public")))
			.stream().findFirst();
	}

	// PostgreSQL INT[] → Integer[] (NULL이면 null)
	private static Integer[] toIntegerArray(Array array) throws SQLException {
		return array == null ? null : (Integer[])array.getArray();
	}
}
