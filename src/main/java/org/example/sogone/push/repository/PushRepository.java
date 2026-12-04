package org.example.sogone.push.repository;

import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 푸시 토큰(user_sessions.push_token)·발송에 필요한 알림·설정 조회 */
@Repository
@RequiredArgsConstructor
public class PushRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** 발송할 알림과 받는 사람의 푸시 설정 */
	public record PushTarget(Long notificationId, Long userId, String type, String targetType, Long targetId,
	                         String message, boolean pushEnabled, boolean pushLike, boolean pushComment,
	                         boolean pushFollow) {
	}

	public record Device(Long sessionId, String platform, String pushToken) {
	}

	public record SessionRef(Long id, boolean expired) {
	}

	public Optional<PushTarget> findTarget(Long notificationId) {
		return jdbc.query("""
				SELECT n.id, n.user_id, n.type, n.target_type, n.target_id, n.message,
				       u.push_enabled, u.push_like, u.push_comment, u.push_follow
				FROM notifications n JOIN users u ON u.id = n.user_id
				WHERE n.id = :id AND u.status <> 'DELETED' AND u.deleted_at IS NULL
				""", Map.of("id", notificationId), (rs, n) -> new PushTarget(rs.getLong("id"), rs.getLong("user_id"),
			rs.getString("type"), rs.getString("target_type"), (Long)rs.getObject("target_id"), rs.getString("message"),
			rs.getBoolean("push_enabled"), rs.getBoolean("push_like"), rs.getBoolean("push_comment"),
			rs.getBoolean("push_follow"))).stream().findFirst();
	}

	/** 푸시 토큰이 있는 살아 있는 세션 (기기) */
	public List<Device> findDevices(Long userId) {
		return jdbc.query("""
				SELECT id, platform, push_token FROM user_sessions
				WHERE user_id = :userId AND push_token IS NOT NULL AND expires_at > now()
				ORDER BY id
				""", Map.of("userId", userId),
			(rs, n) -> new Device(rs.getLong("id"), rs.getString("platform"), rs.getString("push_token")));
	}

	/** 무효 토큰 비우기 (그사이 새 토큰으로 바뀌었으면 건드리지 않음) */
	public void clearToken(Long sessionId, String pushToken) {
		jdbc.update("UPDATE user_sessions SET push_token = NULL WHERE id = :id AND push_token = :token",
			Map.of("id", sessionId, "token", pushToken));
	}

	public Optional<SessionRef> findSession(String refreshTokenHash) {
		return jdbc.query("SELECT id, expires_at <= now() AS expired FROM user_sessions WHERE refresh_token_hash = :hash",
			Map.of("hash", refreshTokenHash), (rs, n) -> new SessionRef(rs.getLong("id"), rs.getBoolean("expired")))
			.stream().findFirst();
	}

	/** 같은 토큰을 가진 다른 세션에서 먼저 비운다 (push_token UNIQUE, 한 기기에서 계정을 바꾼 경우) */
	public void releaseToken(String pushToken, Long exceptSessionId) {
		jdbc.update("UPDATE user_sessions SET push_token = NULL WHERE push_token = :token AND id <> :id",
			Map.of("token", pushToken, "id", exceptSessionId));
	}

	public void updateToken(Long sessionId, String pushToken) {
		jdbc.update("UPDATE user_sessions SET push_token = :token WHERE id = :id",
			new MapSqlParameterSource().addValue("id", sessionId).addValue("token", pushToken, Types.VARCHAR));
	}
}
