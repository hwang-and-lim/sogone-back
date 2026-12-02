package org.example.sogone.music.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.music.dto.MyRating;
import org.example.sogone.music.dto.RatingDetail;
import org.example.sogone.music.dto.RatingSummary;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 별점 조회 (읽기 전용).
 * - 통계는 집계 테이블(track_stats, album_stats)에서 읽는다. 평가를 쓰는 기능이 이 테이블들을 갱신한다
 * - 목록용 조회(수록곡 등)는 id 목록으로 한 번에 읽는다 (곡마다 조회하지 않음)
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

	/** 앨범 별점 통계. 통계 행이 없으면 빈 통계 */
	public RatingDetail findAlbumRating(Long albumId) {
		return jdbc.query("""
				SELECT rating_count, rating_sum, rating_hist, review_count
				FROM album_stats
				WHERE album_id = :albumId
				""",
			Map.of("albumId", albumId),
			(rs, rowNum) -> RatingDetail.of(
				rs.getInt("rating_count"),
				rs.getLong("rating_sum"),
				toIntegerArray(rs.getArray("rating_hist")),
				rs.getInt("review_count")))
			.stream().findFirst()
			.orElseGet(RatingDetail::empty);
	}

	/** 내 앨범 평가. userId가 null(비로그인)이면 조회하지 않는다 */
	public Optional<MyRating> findMyAlbumRating(Long userId, Long albumId) {
		if (userId == null) {
			return Optional.empty();
		}
		return jdbc.query("""
				SELECT id, score, review, is_public
				FROM album_ratings
				WHERE user_id = :userId AND album_id = :albumId
				""",
			Map.of("userId", userId, "albumId", albumId),
			(rs, rowNum) -> new MyRating(
				rs.getLong("id"),
				rs.getInt("score"),
				rs.getString("review"),
				rs.getBoolean("is_public")))
			.stream().findFirst();
	}

	/**
	 * 여러 곡의 별점을 쿼리 한 번으로 조회.
	 * @return 곡 id → 별점. 통계 행이 없는 곡(평가 없음)은 Map에 없다
	 */
	public Map<Long, RatingSummary> findTrackRatingSummaries(Collection<Long> trackIds) {
		if (trackIds.isEmpty()) {
			return Map.of();   // IN () 문법 오류 방지
		}
		Map<Long, RatingSummary> result = new HashMap<>();
		jdbc.query("""
				SELECT track_id, rating_count, rating_sum
				FROM track_stats
				WHERE track_id IN (:trackIds)
				""",
			Map.of("trackIds", trackIds),
			(RowCallbackHandler)rs -> result.put(
				rs.getLong("track_id"),
				RatingSummary.of(rs.getInt("rating_count"), rs.getLong("rating_sum"))));
		return result;
	}

	/**
	 * 여러 곡에 대한 내 별점을 쿼리 한 번으로 조회.
	 * @return 곡 id → 내 별점(1~10). 비로그인이면 빈 Map, 평가하지 않은 곡은 Map에 없다
	 */
	public Map<Long, Integer> findMyTrackScores(Long userId, Collection<Long> trackIds) {
		if (userId == null || trackIds.isEmpty()) {
			return Map.of();
		}
		Map<Long, Integer> result = new HashMap<>();
		jdbc.query("""
				SELECT track_id, score
				FROM track_ratings
				WHERE user_id = :userId AND track_id IN (:trackIds)
				""",
			Map.of("userId", userId, "trackIds", trackIds),
			(RowCallbackHandler)rs -> result.put(rs.getLong("track_id"), rs.getInt("score")));
		return result;
	}

	// PostgreSQL INT[] → Integer[] (NULL이면 null)
	private static Integer[] toIntegerArray(Array array) throws SQLException {
		return array == null ? null : (Integer[])array.getArray();
	}
}
