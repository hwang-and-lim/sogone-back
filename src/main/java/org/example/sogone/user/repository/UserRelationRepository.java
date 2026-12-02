package org.example.sogone.user.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.music.dto.RatingDetail;
import org.example.sogone.user.dto.BlockedUserItem;
import org.example.sogone.user.dto.FollowUserItem;
import org.example.sogone.user.dto.UserProfileResponse;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 사용자 프로필·팔로우·차단 관계 (users, user_follows, user_blocks, user_stats) */
@Repository
@RequiredArgsConstructor
public class UserRelationRepository {
	private static final int HIT_RATE_MIN_COUNT = 5;

	private final NamedParameterJdbcTemplate jdbc;

	public boolean isActiveUser(Long userId) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM users WHERE id = :id AND status <> 'DELETED' AND deleted_at IS NULL)",
			Map.of("id", userId), Boolean.class));
	}

	/** a가 b를 차단했는지 */
	public boolean isBlocking(Long blockerId, Long blockedId) {
		if (blockerId == null || blockedId == null) {
			return false;
		}
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM user_blocks WHERE blocker_id = :a AND blocked_id = :b)",
			Map.of("a", blockerId, "b", blockedId), Boolean.class));
	}

	public boolean isFollowing(Long followerId, Long followeeId) {
		if (followerId == null) {
			return false;
		}
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM user_follows WHERE follower_id = :a AND followee_id = :b)",
			Map.of("a", followerId, "b", followeeId), Boolean.class));
	}

	public Optional<UserProfileResponse> findProfile(Long userId, Long viewerId) {
		return jdbc.query("""
				SELECT u.id, u.nickname, u.bio, u.profile_image_url,
				       COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.review_count, 0) AS review_count,
				       COALESCE(s.follower_count, 0) AS follower_count, COALESCE(s.following_count, 0) AS following_count,
				       COALESCE(s.recommended_track_count, 0) AS recommended_track_count,
				       COALESCE(s.hit_rating_count, 0) AS hit_count, COALESCE(s.hit_rating_sum, 0) AS hit_sum
				FROM users u
				LEFT JOIN user_stats s ON s.user_id = u.id
				WHERE u.id = :userId AND u.status <> 'DELETED' AND u.deleted_at IS NULL
				""",
			Map.of("userId", userId),
			(rs, n) -> {
				int hitCount = rs.getInt("hit_count");
				Double hitRate = hitCount < HIT_RATE_MIN_COUNT ? null
					: RatingDetail.screenAverage(hitCount, rs.getLong("hit_sum"));
				return new UserProfileResponse(
					rs.getLong("id"), rs.getString("nickname"), rs.getString("bio"), rs.getString("profile_image_url"),
					new UserProfileResponse.Stats(rs.getInt("rating_count"), rs.getInt("review_count"),
						rs.getInt("follower_count"), rs.getInt("following_count"), rs.getInt("recommended_track_count"),
						hitRate),
					isFollowing(viewerId, userId),
					isBlocking(viewerId, userId),
					userId.equals(viewerId));
			}).stream().findFirst();
	}

	/** @return 새로 팔로우했으면 true */
	public boolean follow(Long followerId, Long followeeId) {
		int inserted = jdbc.update("""
				INSERT INTO user_follows (follower_id, followee_id) VALUES (:a, :b)
				ON CONFLICT (follower_id, followee_id) DO NOTHING
				""", Map.of("a", followerId, "b", followeeId));
		if (inserted == 1) {
			applyFollowCounts(followerId, followeeId, 1);
		}
		return inserted == 1;
	}

	/** @return 팔로우를 취소했으면 true */
	public boolean unfollow(Long followerId, Long followeeId) {
		int deleted = jdbc.update("DELETE FROM user_follows WHERE follower_id = :a AND followee_id = :b",
			Map.of("a", followerId, "b", followeeId));
		if (deleted == 1) {
			applyFollowCounts(followerId, followeeId, -1);
		}
		return deleted == 1;
	}

	/**
	 * 팔로워·팔로잉 목록 (탈퇴한 사용자는 뺀다). 최근에 팔로우한 순.
	 * @param followers true면 userId의 팔로워, false면 userId가 팔로우하는 사람
	 */
	public List<FollowUserItem> findFollowUsers(Long userId, boolean followers, Long viewerId, int limit, long offset) {
		return jdbc.query("""
				SELECT u.id, u.nickname, u.profile_image_url,
				       CASE WHEN CAST(:viewerId AS BIGINT) IS NULL THEN false
				            ELSE EXISTS (SELECT 1 FROM user_follows v WHERE v.follower_id = :viewerId AND v.followee_id = u.id)
				       END AS following
				""" + followUsers(followers) + """
				ORDER BY f.created_at DESC, u.id DESC
				LIMIT :limit OFFSET :offset
				""",
			new MapSqlParameterSource().addValue("userId", userId).addValue("viewerId", viewerId)
				.addValue("limit", limit).addValue("offset", offset),
			(rs, n) -> new FollowUserItem(rs.getLong("id"), rs.getString("nickname"), rs.getString("profile_image_url"),
				rs.getBoolean("following")));
	}

	public long countFollowUsers(Long userId, boolean followers, Long viewerId) {
		Long count = jdbc.queryForObject("SELECT count(*) " + followUsers(followers),
			new MapSqlParameterSource().addValue("userId", userId).addValue("viewerId", viewerId), Long.class);
		return count == null ? 0 : count;
	}

	private String followUsers(boolean followers) {
		String join = followers ? "u.id = f.follower_id WHERE f.followee_id = :userId"
			: "u.id = f.followee_id WHERE f.follower_id = :userId";
		return "FROM user_follows f JOIN users u ON " + join
			+ " AND u.status <> 'DELETED' AND u.deleted_at IS NULL "
			+ BlockedUsers.excludeFor("u.id") + " ";
	}

	/** @return 새로 차단했으면 true */
	public boolean block(Long blockerId, Long blockedId) {
		return jdbc.update("""
				INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (:a, :b)
				ON CONFLICT (blocker_id, blocked_id) DO NOTHING
				""", Map.of("a", blockerId, "b", blockedId)) == 1;
	}

	public void unblock(Long blockerId, Long blockedId) {
		jdbc.update("DELETE FROM user_blocks WHERE blocker_id = :a AND blocked_id = :b", Map.of("a", blockerId, "b", blockedId));
	}

	/** 내 차단 목록 (최근에 차단한 순). 탈퇴한 사용자도 차단 기록은 남아 있으니 함께 보여 준다 */
	public List<BlockedUserItem> findBlockedUsers(Long blockerId, int limit, long offset) {
		return jdbc.query("""
				SELECT u.id, u.nickname, u.profile_image_url, b.created_at
				FROM user_blocks b JOIN users u ON u.id = b.blocked_id
				WHERE b.blocker_id = :blockerId
				ORDER BY b.created_at DESC, u.id DESC
				LIMIT :limit OFFSET :offset
				""",
			Map.of("blockerId", blockerId, "limit", limit, "offset", offset),
			(rs, n) -> new BlockedUserItem(rs.getLong("id"), rs.getString("nickname"), rs.getString("profile_image_url"),
				rs.getTimestamp("created_at").toInstant()));
	}

	public long countBlockedUsers(Long blockerId) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM user_blocks WHERE blocker_id = :blockerId",
			Map.of("blockerId", blockerId), Long.class);
		return count == null ? 0 : count;
	}

	/** 두 사람의 팔로워·팔로잉 수 증감 (user_stats 행이 없으면 만든다) */
	void applyFollowCounts(Long followerId, Long followeeId, int diff) {
		String sql = """
			INSERT INTO user_stats (user_id, %1$s) VALUES (:userId, GREATEST(:diff, 0))
			ON CONFLICT (user_id) DO UPDATE SET %1$s = GREATEST(user_stats.%1$s + :diff, 0), updated_at = now()
			""";
		jdbc.update(sql.formatted("following_count"), Map.of("userId", followerId, "diff", diff));
		jdbc.update(sql.formatted("follower_count"), Map.of("userId", followeeId, "diff", diff));
	}
}
