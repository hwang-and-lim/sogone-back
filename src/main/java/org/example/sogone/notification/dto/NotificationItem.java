package org.example.sogone.notification.dto;

import java.time.Instant;

import org.example.sogone.user.dto.UserSummary;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 알림 하나 (API 문서 13-1).
 *
 * @param actor  행동한 사람 (탈퇴했으면 닉네임 "탈퇴한 사용자", 운영 알림이면 null)
 * @param target 눌렀을 때 갈 곳 (없으면 null)
 */
public record NotificationItem(
	Long notificationId,
	NotificationType type,
	UserSummary actor,
	Target target,
	String message,
	boolean read,
	Instant createdAt
) {
	public static final String WITHDRAWN_NICKNAME = "탈퇴한 사용자";

	/**
	 * @param appleId TRACK·TRACK_REVIEW(·ALBUM_REVIEW)면 곡(앨범) Apple ID
	 * @param postId  COMMENT면 댓글이 있는 글 id
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Target(TargetType type, Long id, String appleId, Long postId) {
	}
}
