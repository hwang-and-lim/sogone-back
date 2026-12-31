package org.example.sogone.music.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 별점 통계 (곡·앨범 상세용).
 *
 * @param average     화면값 평균 (별점 1~10을 ÷2 한 0.5~5.0, 소수점 한 자리). 평가가 없으면 null
 * @param count       평가 수
 * @param histogram   별점 1~10 각각의 개수 (항상 10칸)
 * @param reviewCount 리뷰(글이나 태그)가 있는 평가 수
 */
public record RatingDetail(
	Double average,
	int count,
	List<Integer> histogram,
	int reviewCount
) {
	public static final int SCORE_LEVELS = 10;

	public static RatingDetail empty() {
		return new RatingDetail(null, 0, zeros(), 0);
	}

	/**
	 * @param ratingSum 별점(1~10) 합계
	 * @param hist      DB의 rating_hist. null이거나 길이가 다르면 10칸에 맞춘다
	 */
	public static RatingDetail of(int count, long ratingSum, Integer[] hist, int reviewCount) {
		return new RatingDetail(screenAverage(count, ratingSum), count, normalize(hist), reviewCount);
	}

	/** 별점 합계·개수 → 화면값 평균 (평균 ÷ 2, 소수점 한 자리 반올림). 평가가 없으면 null */
	public static Double screenAverage(long count, long ratingSum) {
		if (count <= 0) {
			return null;
		}
		return BigDecimal.valueOf(ratingSum)
			.divide(BigDecimal.valueOf(count * 2), 1, RoundingMode.HALF_UP)
			.doubleValue();
	}

	private static List<Integer> normalize(Integer[] hist) {
		if (hist == null) {
			return zeros();
		}
		Integer[] result = new Integer[SCORE_LEVELS];
		for (int i = 0; i < SCORE_LEVELS; i++) {
			result[i] = (i < hist.length && hist[i] != null) ? hist[i] : 0;
		}
		return List.of(result);
	}

	private static List<Integer> zeros() {
		return List.of(0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
	}
}
