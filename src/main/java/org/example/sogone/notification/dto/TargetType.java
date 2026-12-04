package org.example.sogone.notification.dto;

/**
 * 알림을 눌렀을 때 갈 화면.
 * POST 글 상세, COMMENT 댓글이 있는 글, TRACK_REVIEW·ALBUM_REVIEW 곡·앨범 상세의 리뷰, USER 프로필, TRACK 곡 상세, REPORT 알림 상세만
 */
public enum TargetType {
	POST, COMMENT, TRACK_REVIEW, ALBUM_REVIEW, USER, TRACK, REPORT, TAG
}
