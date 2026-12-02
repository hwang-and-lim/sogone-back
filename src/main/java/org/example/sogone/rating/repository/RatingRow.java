package org.example.sogone.rating.repository;

import java.time.Instant;

/** 평가 한 건 (track_ratings·album_ratings 공통 모양) */
public record RatingRow(
	Long id,
	int score,
	String review,
	boolean isPublic,
	String reviewStatus,
	Instant createdAt
) {
	public boolean hasReview() {
		return review != null && !review.isEmpty();
	}
}
