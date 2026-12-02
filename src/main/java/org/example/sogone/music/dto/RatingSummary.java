package org.example.sogone.music.dto;

/**
 * 목록용 짧은 별점 (수록곡·검색 결과 등).
 *
 * @param average 화면값 평균 (0.5~5.0, 소수점 한 자리). 평가가 없으면 null
 * @param count   평가 수
 */
public record RatingSummary(
	Double average,
	int count
) {
	public static RatingSummary empty() {
		return new RatingSummary(null, 0);
	}

	public static RatingSummary of(int count, long ratingSum) {
		return new RatingSummary(RatingDetail.screenAverage(count, ratingSum), count);
	}
}
