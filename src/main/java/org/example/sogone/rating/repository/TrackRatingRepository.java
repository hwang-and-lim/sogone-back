package org.example.sogone.rating.repository;

import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 곡 평가 쓰기 (track_ratings와 함께 지워야 하는 리뷰 좋아요·태그·들어볼래요 표시) */
@Repository
@RequiredArgsConstructor
public class TrackRatingRepository {
	static final RowMapper<RatingRow> ROW = (rs, rowNum) -> new RatingRow(
		rs.getLong("id"),
		rs.getInt("score"),
		rs.getString("review"),
		rs.getBoolean("is_public"),
		rs.getString("review_status"),
		rs.getTimestamp("created_at").toInstant());

	private final NamedParameterJdbcTemplate jdbc;

	/** 내 평가를 잠그고 읽는다 (같은 사용자의 동시 요청이 통계를 두 번 바꾸지 않게) */
	public Optional<RatingRow> findForUpdate(Long userId, Long trackId) {
		return jdbc.query("""
				SELECT id, score, review, is_public, review_status, created_at
				FROM track_ratings
				WHERE user_id = :userId AND track_id = :trackId
				FOR UPDATE
				""",
			Map.of("userId", userId, "trackId", trackId), ROW).stream().findFirst();
	}

	/**
	 * 새 평가 저장. 같은 순간 다른 요청이 먼저 만들었으면(UNIQUE 충돌) empty → 호출한 쪽에서 수정으로 처리
	 */
	public Optional<Long> insert(Long userId, Long trackId, int score, String source) {
		return jdbc.query("""
				INSERT INTO track_ratings (user_id, track_id, score, source)
				VALUES (:userId, :trackId, :score, :source)
				ON CONFLICT (user_id, track_id) DO NOTHING
				RETURNING id
				""",
			new MapSqlParameterSource()
				.addValue("userId", userId).addValue("trackId", trackId)
				.addValue("score", score).addValue("source", source),
			(rs, rowNum) -> rs.getLong("id")).stream().findFirst();
	}

	public void updateScore(Long ratingId, int score) {
		jdbc.update("UPDATE track_ratings SET score = :score, updated_at = now() WHERE id = :id",
			Map.of("score", score, "id", ratingId));
	}

	public void delete(Long ratingId) {
		jdbc.update("DELETE FROM track_ratings WHERE id = :id", Map.of("id", ratingId));
	}

	/** 이 평가(리뷰)에 달린 좋아요 삭제 */
	public void deleteReviewLikes(Long ratingId) {
		jdbc.update("DELETE FROM review_likes WHERE track_rating_id = :id", Map.of("id", ratingId));
	}

	/** 이 곡에 내가 단 태그 삭제 (태그 통계는 태그 기능에서 함께 정리) */
	public void deleteMyTags(Long userId, Long trackId) {
		jdbc.update("DELETE FROM track_tags WHERE user_id = :userId AND track_id = :trackId",
			Map.of("userId", userId, "trackId", trackId));
	}

	/** 들어볼래요에 담아 둔 곡을 평가하면 평가한 시각을 남긴다 */
	public void markWishlistRated(Long userId, Long trackId) {
		jdbc.update("""
				UPDATE wishlist_items SET rated_at = now()
				WHERE user_id = :userId AND track_id = :trackId AND rated_at IS NULL
				""",
			Map.of("userId", userId, "trackId", trackId));
	}
}
