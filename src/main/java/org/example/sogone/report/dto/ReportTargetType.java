package org.example.sogone.report.dto;

/** 신고 대상. 리뷰는 평가 id (track_ratings.id · album_ratings.id) */
public enum ReportTargetType {
	POST, COMMENT, TRACK_REVIEW, ALBUM_REVIEW, USER, COLLECTION
}
