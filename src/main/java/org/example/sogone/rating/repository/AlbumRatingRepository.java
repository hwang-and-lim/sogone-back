package org.example.sogone.rating.repository;

import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 앨범 평가 쓰기 (album_ratings). 곡 평가와 달리 source가 없다 */
@Repository
@RequiredArgsConstructor
public class AlbumRatingRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public Optional<RatingRow> findForUpdate(Long userId, Long albumId) {
		return jdbc.query("""
				SELECT id, score, review, is_public, review_status, created_at
				FROM album_ratings
				WHERE user_id = :userId AND album_id = :albumId
				FOR UPDATE
				""",
			Map.of("userId", userId, "albumId", albumId), TrackRatingRepository.ROW).stream().findFirst();
	}

	public Optional<Long> insert(Long userId, Long albumId, int score) {
		return jdbc.query("""
				INSERT INTO album_ratings (user_id, album_id, score)
				VALUES (:userId, :albumId, :score)
				ON CONFLICT (user_id, album_id) DO NOTHING
				RETURNING id
				""",
			Map.of("userId", userId, "albumId", albumId, "score", score),
			(rs, rowNum) -> rs.getLong("id")).stream().findFirst();
	}

	public void updateScore(Long ratingId, int score) {
		jdbc.update("UPDATE album_ratings SET score = :score, updated_at = now() WHERE id = :id",
			Map.of("score", score, "id", ratingId));
	}

	/** 평가와 그 리뷰의 좋아요를 함께 지운다 */
	public void deleteWithLikes(Long ratingId) {
		jdbc.update("DELETE FROM review_likes WHERE album_rating_id = :id", Map.of("id", ratingId));
		jdbc.update("DELETE FROM album_ratings WHERE id = :id", Map.of("id", ratingId));
	}
}
