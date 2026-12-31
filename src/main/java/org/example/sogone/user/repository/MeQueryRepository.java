package org.example.sogone.user.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.user.dto.MeResponse;
import org.example.sogone.user.dto.PushSettings;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 내 정보 조회·수정 (users, user_auth_providers, user_stats, notifications) */
@Repository
@RequiredArgsConstructor
public class MeQueryRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public Optional<MeResponse> findMe(Long userId) {
		return jdbc.query("""
				SELECT u.id, u.nickname, u.bio, u.profile_image_url, u.role, u.status, u.restricted_until,
				       u.onboarded_at, u.push_enabled, u.push_like, u.push_comment, u.push_follow, u.created_at,
				       p.email, p.email_verified_at, p.provider,
				       COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.album_rating_count, 0) AS album_rating_count,
				       COALESCE(s.review_count, 0) AS review_count, COALESCE(s.follower_count, 0) AS follower_count,
				       COALESCE(s.following_count, 0) AS following_count,
				       (SELECT count(*) FROM notifications n WHERE n.user_id = u.id AND n.read_at IS NULL
				          AND n.created_at >= now() - interval '90 days') AS unread
				FROM users u
				LEFT JOIN LATERAL (
				    -- LOCAL 수단을 먼저, 없으면 먼저 연결한 소셜 수단
				    SELECT email, email_verified_at, provider FROM user_auth_providers
				    WHERE user_id = u.id
				    ORDER BY (provider = 'LOCAL') DESC, created_at, id
				    LIMIT 1
				) p ON true
				LEFT JOIN user_stats s ON s.user_id = u.id
				WHERE u.id = :userId AND u.status <> 'DELETED'
				""",
			Map.of("userId", userId),
			(rs, n) -> new MeResponse(
				rs.getLong("id"),
				rs.getString("nickname"),
				rs.getString("bio"),
				rs.getString("profile_image_url"),
				rs.getString("role"),
				rs.getString("status"),
				toInstant(rs.getTimestamp("restricted_until")),
				rs.getTimestamp("onboarded_at") != null,
				rs.getString("email"),
				// 소셜 수단은 제공자가 이메일을 확인해 주므로 확인된 것으로 본다
				!"LOCAL".equals(rs.getString("provider")) || rs.getTimestamp("email_verified_at") != null,
				new PushSettings(rs.getBoolean("push_enabled"), rs.getBoolean("push_like"),
					rs.getBoolean("push_comment"), rs.getBoolean("push_follow")),
				new MeResponse.Stats(rs.getInt("rating_count"), rs.getInt("album_rating_count"),
					rs.getInt("review_count"), rs.getInt("follower_count"), rs.getInt("following_count")),
				rs.getInt("unread"),
				toInstant(rs.getTimestamp("created_at"))))
			.stream().findFirst();
	}

	public boolean isNicknameTakenByOther(Long userId, String nickname) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM users WHERE nickname = :nickname AND id <> :userId)",
			Map.of("nickname", nickname, "userId", userId), Boolean.class));
	}

	/** null인 값은 그대로 둔다 (COALESCE), clearBio·clearImage면 비운다 */
	public String findProfileImageUrl(Long userId) {
		return jdbc.queryForObject("SELECT profile_image_url FROM users WHERE id = :userId", Map.of("userId", userId),
			String.class);
	}

	/** @return 바꾸기 전 이미지 주소 (없었으면 null). 동시에 올려도 이전 주소를 하나씩 정확히 돌려준다 */
	public String replaceProfileImage(Long userId, String url) {
		return jdbc.queryForObject("""
				WITH old AS (SELECT id, profile_image_url FROM users WHERE id = :userId FOR UPDATE)
				UPDATE users u SET profile_image_url = :url, updated_at = now()
				FROM old WHERE u.id = old.id
				RETURNING old.profile_image_url
				""", Map.of("userId", userId, "url", url), String.class);
	}

	public void updateProfile(Long userId, String nickname, String bio, boolean clearBio, String profileImageUrl,
		boolean clearImage) {
		jdbc.update("""
				UPDATE users SET
					nickname          = COALESCE(:nickname, nickname),
					bio               = CASE WHEN :clearBio THEN NULL ELSE COALESCE(:bio, bio) END,
					profile_image_url = CASE WHEN :clearImage THEN NULL ELSE COALESCE(:image, profile_image_url) END,
					updated_at        = now()
				WHERE id = :userId
				""",
			new MapSqlParameterSource()
				.addValue("userId", userId).addValue("nickname", nickname)
				.addValue("bio", bio).addValue("clearBio", clearBio)
				.addValue("image", profileImageUrl).addValue("clearImage", clearImage));
	}

	public void updatePushSettings(Long userId, PushSettings settings) {
		jdbc.update("""
				UPDATE users SET push_enabled = :enabled, push_like = :like, push_comment = :comment,
				                 push_follow = :follow, updated_at = now()
				WHERE id = :userId
				""",
			Map.of("userId", userId, "enabled", settings.enabled(), "like", settings.like(),
				"comment", settings.comment(), "follow", settings.follow()));
	}

	private static Instant toInstant(Timestamp ts) {
		return ts == null ? null : ts.toInstant();
	}
}
