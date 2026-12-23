package org.example.sogone.taste;

/**
 * 취향 프로필·곡 유사도 가중치 (기획서 5.2).
 * 시작값이다. 추천 노출 결과를 보고 조정한다
 */
public final class TasteWeights {
	private TasteWeights() {
	}

	/* ---------- 신호 (별점 score는 1~10, 화면 ★0.5~5.0의 두 배) ---------- */

	/** ★4.5~5.0 강한 긍정 */
	public static final double STRONG_POSITIVE = 1.0;
	/** ★3.5~4.0 약한 긍정 */
	public static final double WEAK_POSITIVE = 0.5;
	/** ★2.5~3.0 중립 */
	public static final double NEUTRAL = 0.0;
	/** ★2.0 이하 부정 */
	public static final double NEGATIVE = -0.8;

	/** 평균 별점 보정: (내 점수 - 내 평균) × 이 값, ±BIAS_LIMIT 안에서 */
	public static final double BIAS_FACTOR = 0.1;
	public static final double BIAS_LIMIT = 0.3;
	/** 평가가 이만큼 쌓여야 평균 보정을 한다 (적으면 평균이 흔들림) */
	public static final int BIAS_MIN_RATINGS = 5;
	/** 리뷰까지 쓴 평가는 신호를 조금 키운다 (보조 특성) */
	public static final double REVIEW_BOOST = 1.2;

	/** 들어볼래요 (아직 평가 전): 약한 관심 */
	public static final double WISHLIST = 0.3;
	/** 추천에서 관심 없어요: 부정 */
	public static final double NOT_INTERESTED = -0.5;
	/** 커뮤니티 글 좋아요 → 첨부 곡: 약한 긍정 */
	public static final double POST_LIKE = 0.3;
	/** 추천 글 작성 → 첨부 곡: 강한 긍정 */
	public static final double RECOMMEND_POST = 1.0;
	/** 내가 곡에 단 태그: 태그 취향에 직접 더한다 */
	public static final double OWN_TAG = 0.4;

	/* ---------- 곡 특성 (프로필·유사도 공통) ---------- */

	public static final double PRIMARY_GENRE = 1.0;
	public static final double SUB_GENRE = 0.5;
	/** 유사도에서 차원별 비중 */
	public static final double SIM_GENRE = 1.0;
	public static final double SIM_ARTIST = 1.5;
	public static final double SIM_TAG = 1.0;
	public static final double SIM_DECADE = 0.5;

	/* ---------- 결과 크기 ---------- */

	/** 프로필 차원마다 남길 항목 수 */
	public static final int PROFILE_TOP = 20;
	/** 곡마다 남길 비슷한 곡 수 */
	public static final int SIMILAR_TOP = 50;
	/** 이보다 낮은 내용 유사도는 버린다 */
	public static final double CONTENT_MIN_SIMILARITY = 0.1;
	/** CF에서 "높게 평가"로 보는 점수 (★3.5 이상) */
	public static final int CF_LIKE_SCORE = 7;

	public static double ratingWeight(int score) {
		if (score >= 9) {
			return STRONG_POSITIVE;
		}
		if (score >= 7) {
			return WEAK_POSITIVE;
		}
		return score >= 5 ? NEUTRAL : NEGATIVE;
	}

	/** 별점 신호: 구간 가중치 + 내 평균 대비 보정, 리뷰가 있으면 강화 */
	public static double ratingSignal(int score, Double userAverage, int userRatingCount, boolean hasReview) {
		double weight = ratingWeight(score);
		if (userAverage != null && userRatingCount >= BIAS_MIN_RATINGS) {
			double bias = (score - userAverage) * BIAS_FACTOR;
			weight += Math.max(-BIAS_LIMIT, Math.min(BIAS_LIMIT, bias));
		}
		return hasReview ? weight * REVIEW_BOOST : weight;
	}
}
