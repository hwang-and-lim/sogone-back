package org.example.sogone.recommendation.dto;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;

/**
 * 추천 곡 한 줄. 예상 별점은 주지 않는다 (rating은 다른 사람들 평균)
 *
 * @param impressionId 반응 기록(POST /api/recommendations/impressions/{id}/action)에 쓴다
 * @param myScore      내 별점 1~10 (평가 전이면 null)
 */
public record RecItem(
	Long impressionId,
	TrackCard.Track track,
	RatingSummary rating,
	String reason,
	Integer myScore,
	boolean inWishlist
) {
}
