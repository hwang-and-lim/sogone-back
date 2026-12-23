package org.example.sogone.notification.repository;

import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.notification.dto.NotificationItem;
import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.outbox.OutboxEventTypes;
import org.example.sogone.outbox.OutboxRepository;
import org.example.sogone.user.dto.UserSummary;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 알림 저장·조회 (notifications, outbox_events) */
@Repository
@RequiredArgsConstructor
public class NotificationRepository {
	/** 목록·안 읽은 수에 쓰는 보관 기간 (GET /api/me의 unreadNotificationCount도 같은 조건) */
	public static final String RECENT = "created_at >= now() - interval '90 days'";

	private final NamedParameterJdbcTemplate jdbc;
	private final OutboxRepository outboxRepository;

	/** 묶을 수 있는 1시간 안의 같은 알림 (잠금) */
	public Optional<Grouped> findGroupable(Long userId, NotificationType type, TargetType targetType, Long targetId) {
		return jdbc.query("""
				SELECT id, actor_id, actor_count FROM notifications
				WHERE user_id = :userId AND type = :type AND target_type = :targetType AND target_id = :targetId
				  AND created_at >= now() - interval '1 hour'
				ORDER BY created_at DESC LIMIT 1
				FOR UPDATE
				""", new MapSqlParameterSource().addValue("userId", userId).addValue("type", type.name())
				.addValue("targetType", targetType.name()).addValue("targetId", targetId),
			(rs, n) -> new Grouped(rs.getLong("id"), (Long)rs.getObject("actor_id"), rs.getInt("actor_count")))
			.stream().findFirst();
	}

	public record Grouped(Long id, Long actorId, int actorCount) {
	}

	/** 묶기: 마지막 행동한 사람·사람 수·문구를 바꾸고 다시 안 읽음 + 맨 위로 */
	public void regroup(Long id, Long actorId, int actorCount, String message) {
		jdbc.update("""
				UPDATE notifications SET actor_id = :actorId, actor_count = :count, message = :message,
				                         read_at = NULL, created_at = now()
				WHERE id = :id
				""", Map.of("id", id, "actorId", actorId, "count", actorCount, "message", message));
	}

	public Long insert(Long userId, NotificationType type, Long actorId, TargetType targetType, Long targetId,
		String message) {
		return jdbc.queryForObject("""
				INSERT INTO notifications (user_id, type, actor_id, target_type, target_id, message)
				VALUES (:userId, :type, :actorId, :targetType, :targetId, :message) RETURNING id
				""", new MapSqlParameterSource().addValue("userId", userId).addValue("type", type.name())
				.addValue("actorId", actorId, Types.BIGINT)
				.addValue("targetType", targetType == null ? null : targetType.name(), Types.VARCHAR)
				.addValue("targetId", targetId, Types.BIGINT).addValue("message", message, Types.VARCHAR),
			Long.class);
	}

	/** 푸시 발송 요청을 outbox에 남긴다 (PushDispatchHandler가 발송) */
	public void addPushEvent(Long notificationId, Long userId, NotificationType type) {
		outboxRepository.append("NOTIFICATION", notificationId, OutboxEventTypes.PUSH_REQUESTED,
			"{\"notificationId\":%d,\"userId\":%d,\"type\":\"%s\"}".formatted(notificationId, userId, type.name()));
	}

	public Optional<String> findActiveNickname(Long userId) {
		return jdbc.queryForList("SELECT nickname FROM users WHERE id = :id AND status <> 'DELETED' AND deleted_at IS NULL",
			Map.of("id", userId), String.class).stream().findFirst();
	}

	/* ========================= 조회·읽음 ========================= */

	public List<NotificationItem> findPage(Long userId, int size, long offset) {
		return jdbc.query("""
				SELECT n.id, n.type, n.target_type, n.target_id, n.message, n.read_at IS NOT NULL AS is_read, n.created_at,
				       u.id AS actor_id, u.nickname, u.profile_image_url,
				       (u.status = 'DELETED' OR u.deleted_at IS NOT NULL) AS actor_withdrawn,
				       CASE n.target_type
				           WHEN 'TRACK' THEN (SELECT apple_id FROM tracks WHERE id = n.target_id)
				           WHEN 'TRACK_REVIEW' THEN (SELECT t.apple_id FROM track_ratings r JOIN tracks t ON t.id = r.track_id
				                                     WHERE r.id = n.target_id)
				           WHEN 'ALBUM_REVIEW' THEN (SELECT a.apple_id FROM album_ratings r JOIN albums a ON a.id = r.album_id
				                                     WHERE r.id = n.target_id)
				       END AS apple_id,
				       CASE WHEN n.target_type = 'COMMENT' THEN (SELECT post_id FROM comments WHERE id = n.target_id) END
				           AS post_id
				FROM notifications n
				LEFT JOIN users u ON u.id = n.actor_id
				WHERE n.user_id = :userId AND n.""" + RECENT + """

				ORDER BY n.created_at DESC, n.id DESC
				LIMIT :size OFFSET :offset
				""", Map.of("userId", userId, "size", size, "offset", offset), (rs, n) -> {
				UserSummary actor = null;
				if (rs.getObject("actor_id") != null) {
					actor = rs.getBoolean("actor_withdrawn")
						? new UserSummary(rs.getLong("actor_id"), NotificationItem.WITHDRAWN_NICKNAME, null)
						: new UserSummary(rs.getLong("actor_id"), rs.getString("nickname"), rs.getString("profile_image_url"));
				}
				NotificationItem.Target target = rs.getString("target_type") == null ? null
					: new NotificationItem.Target(TargetType.valueOf(rs.getString("target_type")),
					(Long)rs.getObject("target_id"), rs.getString("apple_id"), (Long)rs.getObject("post_id"));
				return new NotificationItem(rs.getLong("id"), NotificationType.valueOf(rs.getString("type")), actor, target,
					rs.getString("message"), rs.getBoolean("is_read"), rs.getTimestamp("created_at").toInstant());
			});
	}

	public long count(Long userId) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = :userId AND " + RECENT,
			Map.of("userId", userId), Long.class);
		return count == null ? 0 : count;
	}

	public long countUnread(Long userId) {
		Long count = jdbc.queryForObject(
			"SELECT count(*) FROM notifications WHERE user_id = :userId AND read_at IS NULL AND " + RECENT,
			Map.of("userId", userId), Long.class);
		return count == null ? 0 : count;
	}

	/** @return 내 알림이면 true (이미 읽었어도) */
	public boolean markRead(Long userId, Long id) {
		return jdbc.update("UPDATE notifications SET read_at = COALESCE(read_at, now()) WHERE id = :id AND user_id = :userId",
			Map.of("id", id, "userId", userId)) == 1;
	}

	public void markAllRead(Long userId) {
		jdbc.update("UPDATE notifications SET read_at = now() WHERE user_id = :userId AND read_at IS NULL",
			Map.of("userId", userId));
	}
}
