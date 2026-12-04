package org.example.sogone.recommendation;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 추천 후보 점수 (기획서 5.4). 시작값이며 노출 결과를 보고 조정한다.
 * 점수 = 0.4 취향 일치 + 0.3 유사도 + 0.2 품질 + 0.1 신선도 (각 0~1)
 */
public final class RecWeights {
	private RecWeights() {
	}

	public static final double TASTE = 0.4;
	public static final double SIMILARITY = 0.3;
	public static final double QUALITY = 0.2;
	public static final double FRESHNESS = 0.1;

	/** 베이지안 평균: 평가가 적은 곡은 ★3.0(6점)에 가깝게 본다 */
	public static final double PRIOR_MEAN = 6.0;
	public static final int PRIOR_COUNT = 5;
	/** 발매일이 없을 때 신선도 */
	public static final double UNKNOWN_FRESHNESS = 0.3;
	/** 이만큼 지나면 신선도 0 */
	public static final int FRESHNESS_YEARS = 10;

	/** 섹션마다 저장할 후보 수 */
	public static final int CANDIDATES_PER_SECTION = 100;
	/** 홈 섹션·새로고침 기본 곡 수, 새로고침 최대 */
	public static final int SECTION_SIZE = 10;
	public static final int MAX_SECTION_SIZE = 20;
	/** 오늘의 추천 곡 수 */
	public static final int DAILY_SIZE = 3;
	/** 홈 커뮤니티 글 수 */
	public static final int COMMUNITY_SIZE = 5;
	/** 이 유사도 이상이면 "좋아한 곡들과 결이 비슷해요" */
	public static final double SIMILAR_REASON_MIN = 0.3;
	public static final String ALGORITHM = "content-v1";

	public static double quality(int ratingCount, long ratingSum) {
		return (PRIOR_MEAN * PRIOR_COUNT + ratingSum) / (PRIOR_COUNT + ratingCount) / 10.0;
	}

	public static double freshness(LocalDate releaseDate, LocalDate today) {
		if (releaseDate == null) {
			return UNKNOWN_FRESHNESS;
		}
		double years = ChronoUnit.DAYS.between(releaseDate, today) / 365.0;
		return Math.max(0, Math.min(1, 1 - years / FRESHNESS_YEARS));
	}

	public static double score(double taste, double similarity, double quality, double freshness) {
		return TASTE * clamp(taste) + SIMILARITY * clamp(similarity) + QUALITY * clamp(quality)
			+ FRESHNESS * clamp(freshness);
	}

	public static double clamp(double value) {
		return Math.max(0, Math.min(1, value));
	}
}
