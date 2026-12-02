package org.example.sogone.rating.dto;

import java.time.Instant;

import org.example.sogone.user.dto.UserSummary;

/** 리뷰 목록의 "평가 항목" (API 문서 6-5) */
public record ReviewItem(
	Long ratingId,
	UserSummary user,
	int score,
	String review,
	int likeCount,
	boolean likedByMe,   // 비로그인이면 false
	Instant updatedAt
) {
}
