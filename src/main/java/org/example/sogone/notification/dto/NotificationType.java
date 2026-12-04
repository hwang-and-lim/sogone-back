package org.example.sogone.notification.dto;

/**
 * 알림 종류 (API 문서 13-3).
 * grouped: 같은 대상에 1시간 안에 다시 생기면 하나로 묶는 좋아요 알림
 */
public enum NotificationType {
	POST_LIKE(true), REVIEW_LIKE(true), COMMENT_LIKE(true),
	COMMENT(false), FOLLOW(false),
	REPORT_RESULT(false), SANCTION(false), TRACK_ERROR_FIXED(false), TAG_PROMOTED(false), SYSTEM(false);

	private final boolean grouped;

	NotificationType(boolean grouped) {
		this.grouped = grouped;
	}

	public boolean grouped() {
		return grouped;
	}
}
