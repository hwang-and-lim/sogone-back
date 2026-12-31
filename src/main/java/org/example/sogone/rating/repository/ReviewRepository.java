package org.example.sogone.rating.repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.rating.dto.ReviewItem;
import org.example.sogone.rating.dto.ReviewSort;
import org.example.sogone.tag.dto.TagSummary;
import org.example.sogone.user.dto.UserSummary;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 리뷰 쓰기·삭제·목록·좋아요 (곡·앨범 공통, RatingTarget으로 테이블을 고른다) */
@Repository
@RequiredArgsConstructor
public class ReviewRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** 대상(곡·앨범)의 DB id. Apple ID로 찾는다 */
	public Optional<Long> findTargetId(RatingTarget target, String appleId) {
		return jdbc.query("SELECT id FROM " + target.catalogTable + " WHERE apple_id = :appleId",
			Map.of("appleId", appleId), (rs, n) -> rs.getLong("id")).stream().findFirst();
	}

	public Optional<RatingRow> findForUpdate(RatingTarget target, Long userId, Long targetId) {
		return jdbc.query("SELECT id, score, review, is_public, review_status, created_at FROM " + target.ratingTable
				+ " WHERE user_id = :userId AND " + target.targetColumn + " = :targetId FOR UPDATE",
			Map.of("userId", userId, "targetId", targetId), TrackRatingRepository.ROW).stream().findFirst();
	}

	public void writeReview(RatingTarget target, Long ratingId, String review, boolean isPublic) {
		jdbc.update("UPDATE " + target.ratingTable
				+ " SET review = :review, is_public = :isPublic, updated_at = now() WHERE id = :id",
			Map.of("review", review, "isPublic", isPublic, "id", ratingId));
	}

	/** 글만 비운다 (별점·태그·좋아요는 남김) */
	public void clearReview(RatingTarget target, Long ratingId) {
		jdbc.update("UPDATE " + target.ratingTable + " SET review = NULL, updated_at = now() WHERE id = :id",
			Map.of("id", ratingId));
	}

	/** 글도 태그도 없어져 더는 리뷰가 아닐 때 받은 좋아요를 지운다 */
	public void clearLikes(RatingTarget target, Long ratingId) {
		jdbc.update("DELETE FROM review_likes WHERE " + target.likeColumn + " = :id", Map.of("id", ratingId));
		jdbc.update("UPDATE " + target.ratingTable + " SET like_count = 0 WHERE id = :id", Map.of("id", ratingId));
	}

	/** 태그를 바꿨을 때 고친 시각을 남긴다. isPublic이 null이면 공개 여부는 그대로 둔다 */
	public void touch(RatingTarget target, Long ratingId, Boolean isPublic) {
		jdbc.update("UPDATE " + target.ratingTable
				+ " SET is_public = COALESCE(CAST(:isPublic AS boolean), is_public), updated_at = now() WHERE id = :id",
			new MapSqlParameterSource().addValue("isPublic", isPublic).addValue("id", ratingId));
	}

	/** 이 사용자가 이 곡에 단 태그가 있는지. 앨범에는 태그를 달 수 없어 항상 false */
	public boolean hasTags(RatingTarget target, Long userId, Long targetId) {
		return target == RatingTarget.TRACK && Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM track_tags WHERE user_id = :userId AND track_id = :targetId)",
			Map.of("userId", userId, "targetId", targetId), Boolean.class));
	}

	/**
	 * 리뷰 목록: 공개 + 정상 상태 + 글이나 태그가 있는 평가만, 내가 차단한 사용자는 뺀다
	 * @param viewerId 보는 사용자 (비로그인이면 null → 차단 조건·likedByMe 없음)
	 */
	public List<ReviewItem> findReviews(RatingTarget target, Long targetId, ReviewSort sort, Long viewerId,
		int limit, long offset) {
		String order = sort == ReviewSort.POPULAR
			? "r.like_count DESC, r.updated_at DESC, r.id DESC"
			: "r.updated_at DESC, r.id DESC";
		String sql = """
			SELECT r.id, r.score, r.review, r.like_count, r.updated_at,
			       u.id AS user_id, u.nickname, u.profile_image_url,
			       CASE WHEN CAST(:viewerId AS BIGINT) IS NULL THEN false
			            ELSE EXISTS (SELECT 1 FROM review_likes l WHERE l.%s = r.id AND l.user_id = :viewerId) END AS liked,
			       %s
			""".formatted(target.likeColumn, target.tagColumnsSql("r")) + visibleReviews(target) + " ORDER BY " + order + " LIMIT :limit OFFSET :offset";

		return jdbc.query(sql, params(targetId, viewerId).addValue("limit", limit).addValue("offset", offset),
			(rs, n) -> new ReviewItem(
				rs.getLong("id"),
				new UserSummary(rs.getLong("user_id"), rs.getString("nickname"), rs.getString("profile_image_url")),
				rs.getInt("score"),
				rs.getString("review"),
				TagSummary.fromArrays(rs),
				rs.getInt("like_count"),
				rs.getBoolean("liked"),
				toInstant(rs.getTimestamp("updated_at"))));
	}

	public long countReviews(RatingTarget target, Long targetId, Long viewerId) {
		Long count = jdbc.queryForObject("SELECT count(*) " + visibleReviews(target), params(targetId, viewerId), Long.class);
		return count == null ? 0 : count;
	}

	/** 좋아요를 누를 수 있는 리뷰(공개·정상·글이나 태그 있음)인지 확인하고 행을 잠근다. 아니면 empty */
	public Optional<Long> lockVisibleReview(RatingTarget target, Long ratingId) {
		return jdbc.query("SELECT r.user_id FROM " + target.ratingTable
				+ " r WHERE r.id = :id AND " + target.hasReviewSql("r") + " AND r.is_public = true AND r.review_status = 'NORMAL' FOR UPDATE OF r",
			Map.of("id", ratingId), (rs, n) -> rs.getLong("user_id")).stream().findFirst();
	}

	/** @return 새로 눌렀으면 true (이미 눌렀으면 UNIQUE 충돌을 무시하고 false) */
	public boolean like(RatingTarget target, Long userId, Long ratingId) {
		int inserted = jdbc.update("INSERT INTO review_likes (user_id, " + target.likeColumn + ") VALUES (:userId, :id) "
				+ "ON CONFLICT (user_id, " + target.likeColumn + ") WHERE " + target.likeColumn + " IS NOT NULL DO NOTHING",
			Map.of("userId", userId, "id", ratingId));
		if (inserted == 1) {
			jdbc.update("UPDATE " + target.ratingTable + " SET like_count = like_count + 1 WHERE id = :id", Map.of("id", ratingId));
		}
		return inserted == 1;
	}

	/** @return 취소했으면 true (누르지 않았으면 false) */
	public boolean unlike(RatingTarget target, Long userId, Long ratingId) {
		int deleted = jdbc.update("DELETE FROM review_likes WHERE user_id = :userId AND " + target.likeColumn + " = :id",
			Map.of("userId", userId, "id", ratingId));
		if (deleted == 1) {
			jdbc.update("UPDATE " + target.ratingTable + " SET like_count = GREATEST(like_count - 1, 0) WHERE id = :id",
				Map.of("id", ratingId));
		}
		return deleted == 1;
	}

	public int likeCount(RatingTarget target, Long ratingId) {
		Integer count = jdbc.queryForObject("SELECT like_count FROM " + target.ratingTable + " WHERE id = :id",
			Map.of("id", ratingId), Integer.class);
		return count == null ? 0 : count;
	}

	private String visibleReviews(RatingTarget target) {
		return """
			FROM %s r
			JOIN users u ON u.id = r.user_id
			WHERE r.%s = :targetId
			  AND %s
			  AND r.is_public = true
			  AND r.review_status = 'NORMAL'
			  AND (CAST(:viewerId AS BIGINT) IS NULL OR NOT EXISTS (
			        SELECT 1 FROM user_blocks b WHERE b.blocker_id = :viewerId AND b.blocked_id = r.user_id))
			""".formatted(target.ratingTable, target.targetColumn, target.hasReviewSql("r"));
	}

	private MapSqlParameterSource params(Long targetId, Long viewerId) {
		return new MapSqlParameterSource().addValue("targetId", targetId).addValue("viewerId", viewerId);
	}

	private static java.time.Instant toInstant(Timestamp ts) {
		return ts == null ? null : ts.toInstant();
	}
}
