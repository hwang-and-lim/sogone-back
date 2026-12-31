package org.example.sogone.rating.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.example.sogone.rating.dto.UserRatingItem;
import org.example.sogone.rating.dto.UserRatingSort;
import org.example.sogone.tag.dto.TagSummary;
import org.example.sogone.user.dto.UserSummary;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 한 사용자의 평가 목록 (내 평가 6-7, 남의 공개 평가 4-3). 곡·앨범 공통.
 * owner = 본인이면 나만 보기 리뷰도 그대로, 남이면 나만 보기·가려진 리뷰는 글만 null
 */
@Repository
@RequiredArgsConstructor
public class UserRatingQueryRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public List<UserRatingItem> findRatings(RatingTarget target, Long ownerId, Long viewerId, boolean owner,
		Integer score, boolean reviewOnly, UserRatingSort sort, int limit, long offset) {
		String order = switch (sort) {
			case LATEST -> "r.updated_at DESC, r.id DESC";
			case SCORE_DESC -> "r.score DESC, r.updated_at DESC, r.id DESC";
			case SCORE_ASC -> "r.score ASC, r.updated_at DESC, r.id DESC";
		};
		String catalogColumns = target == RatingTarget.TRACK
			? "c.title, c.artist_display_name, c.preview_url, c.available, a.title AS album_title, a.artwork_url, NULL::date AS release_date"
			: "c.title, c.artist_display_name, NULL AS preview_url, true AS available, NULL AS album_title, c.artwork_url, c.release_date";
		String catalogJoin = target == RatingTarget.TRACK
			? "JOIN tracks c ON c.id = r.track_id JOIN albums a ON a.id = c.album_id"
			: "JOIN albums c ON c.id = r.album_id";

		String sql = """
			SELECT r.id, r.score, r.review, r.is_public, r.review_status, r.like_count, r.updated_at,
			       u.id AS user_id, u.nickname, u.profile_image_url,
			       c.apple_id, %s,
			       CASE WHEN CAST(:viewerId AS BIGINT) IS NULL THEN false
			            ELSE EXISTS (SELECT 1 FROM review_likes l WHERE l.%s = r.id AND l.user_id = :viewerId) END AS liked,
			       %s
			FROM %s r
			JOIN users u ON u.id = r.user_id
			%s
			WHERE r.user_id = :ownerId
			  AND (CAST(:score AS INT) IS NULL OR r.score = :score)
			  %s
			ORDER BY %s
			LIMIT :limit OFFSET :offset
			""".formatted(catalogColumns, target.likeColumn, target.tagColumnsSql("r"), target.ratingTable, catalogJoin,
			reviewFilter(target, reviewOnly, owner), order);

		return jdbc.query(sql, params(ownerId, score).addValue("viewerId", viewerId)
			.addValue("limit", limit).addValue("offset", offset), (rs, n) -> toItem(rs, target, owner));
	}

	public long count(RatingTarget target, Long ownerId, Integer score, boolean owner, boolean reviewOnly) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM " + target.ratingTable
				+ " r WHERE r.user_id = :ownerId AND (CAST(:score AS INT) IS NULL OR r.score = :score) "
				+ reviewFilter(target, reviewOnly, owner),
			params(ownerId, score), Long.class);
		return count == null ? 0 : count;
	}

	/** 별점 1~10별 개수 (없는 별점은 0) */
	public Map<String, Integer> scoreCounts(RatingTarget target, Long ownerId) {
		Map<String, Integer> counts = new LinkedHashMap<>();
		for (int s = 1; s <= 10; s++) {
			counts.put(String.valueOf(s), 0);
		}
		jdbc.query("SELECT score, count(*) AS cnt FROM " + target.ratingTable + " WHERE user_id = :ownerId GROUP BY score",
			Map.of("ownerId", ownerId),
			(RowCallbackHandler)rs -> counts.put(String.valueOf(rs.getInt("score")), rs.getInt("cnt")));
		return counts;
	}

	/** 리뷰만: 글이나 태그가 있고, 남이 보면 공개·정상인 것만 */
	private static String reviewFilter(RatingTarget target, boolean reviewOnly, boolean owner) {
		if (!reviewOnly) {
			return "";
		}
		String hasReview = "AND " + target.hasReviewSql("r");
		return owner ? hasReview : hasReview + " AND r.is_public = true AND r.review_status = 'NORMAL'";
	}

	private UserRatingItem toItem(ResultSet rs, RatingTarget target, boolean owner) throws SQLException {
		boolean visibleReview = owner || (rs.getBoolean("is_public") && "NORMAL".equals(rs.getString("review_status")));
		boolean available = rs.getBoolean("available");
		UserRatingItem.TrackSummary track = target == RatingTarget.TRACK
			? new UserRatingItem.TrackSummary(rs.getString("apple_id"), rs.getString("title"),
				rs.getString("artist_display_name"), rs.getString("album_title"), rs.getString("artwork_url"),
				available ? rs.getString("preview_url") : null)
			: null;
		UserRatingItem.AlbumSummary album = target == RatingTarget.ALBUM
			? new UserRatingItem.AlbumSummary(rs.getString("apple_id"), rs.getString("title"),
				rs.getString("artist_display_name"), rs.getObject("release_date", java.time.LocalDate.class),
				rs.getString("artwork_url"))
			: null;

		return new UserRatingItem(
			rs.getLong("id"),
			new UserSummary(rs.getLong("user_id"), rs.getString("nickname"), rs.getString("profile_image_url")),
			rs.getInt("score"),
			visibleReview ? rs.getString("review") : null,
			visibleReview ? TagSummary.fromArrays(rs) : List.of(),
			rs.getBoolean("is_public"),
			rs.getInt("like_count"),
			rs.getBoolean("liked"),
			rs.getTimestamp("updated_at").toInstant(),
			track,
			album);
	}

	private MapSqlParameterSource params(Long ownerId, Integer score) {
		return new MapSqlParameterSource().addValue("ownerId", ownerId).addValue("score", score);
	}
}
