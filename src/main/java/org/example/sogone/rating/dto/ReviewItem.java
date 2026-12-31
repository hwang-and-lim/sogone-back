package org.example.sogone.rating.dto;

import java.time.Instant;
import java.util.List;

import org.example.sogone.tag.dto.TagSummary;
import org.example.sogone.user.dto.UserSummary;

/** 리뷰 목록의 "평가 항목" (API 문서 6-5) */
public record ReviewItem(
	Long ratingId,
	UserSummary user,
	int score,
	String review,         // 글 없이 태그만 달았으면 null
	List<TagSummary> tags, // 작성자가 이 곡에 단 태그. 앨범 리뷰면 빈 목록
	int likeCount,
	boolean likedByMe,   // 비로그인이면 false
	Instant updatedAt
) {
}
