package org.example.sogone.rating.dto;

import org.example.sogone.music.dto.RatingSummary;

/**
 * 별점·리뷰 저장 결과.
 *
 * @param trackRating 저장 후 이 곡의 평균·개수 (앨범 평가면 앨범의 평균·개수)
 * @param created     처음 평가했으면 true, 바꿨으면 false
 */
public record RatingResponse(
	Long ratingId,
	int score,
	String review,
	boolean isPublic,
	RatingSummary trackRating,
	boolean created
) {
}
