package org.example.sogone.rating.repository;

/**
 * 평가 하나가 바뀔 때 통계에 더할 변화량.
 *
 * @param countDiff  평가 수 변화 (+1 새 평가, -1 삭제)
 * @param sumDiff    별점 합계 변화
 * @param histDiff   별점 1~10 칸별 변화 (index 0 = 별점 1)
 * @param reviewDiff 리뷰 수 변화
 */
public record StatsDelta(
	int countDiff,
	int sumDiff,
	int[] histDiff,
	int reviewDiff
) {
	public static StatsDelta created(int score) {
		return new StatsDelta(1, score, hist(score, 1), 0);
	}

	public static StatsDelta changed(int oldScore, int newScore) {
		int[] hist = hist(oldScore, -1);
		hist[newScore - 1] += 1;
		return new StatsDelta(0, newScore - oldScore, hist, 0);
	}

	public static StatsDelta deleted(int score, boolean hadReview) {
		return new StatsDelta(-1, -score, hist(score, -1), hadReview ? -1 : 0);
	}

	/** 리뷰만 생기거나(+1) 없어질 때(-1) */
	public static StatsDelta review(int diff) {
		return new StatsDelta(0, 0, new int[10], diff);
	}

	public boolean isEmpty() {
		if (countDiff != 0 || sumDiff != 0 || reviewDiff != 0) {
			return false;
		}
		for (int d : histDiff) {
			if (d != 0) {
				return false;
			}
		}
		return true;
	}

	private static int[] hist(int score, int diff) {
		int[] hist = new int[10];
		hist[score - 1] = diff;
		return hist;
	}
}
