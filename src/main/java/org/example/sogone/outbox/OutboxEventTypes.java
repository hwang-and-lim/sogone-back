package org.example.sogone.outbox;

/** outbox 이벤트 종류 */
public final class OutboxEventTypes {
	/** 알림 푸시 발송 요청 (aggregate: NOTIFICATION) */
	public static final String PUSH_REQUESTED = "PUSH_REQUESTED";
	/** 온보딩 완료 → 추천 후보 계산 요청 (aggregate: USER) */
	public static final String ONBOARDING_COMPLETED = "OnboardingCompleted";
	/** 곡 평가 생성·변경 → 추천 갱신 (aggregate: TRACK_RATING) */
	public static final String RATING_CREATED = "RatingCreated";
	public static final String RATING_CHANGED = "RatingChanged";

	/** 아티스트 인기곡 저장 요청 (aggregate: ARTIST) */
	public static final String ARTIST_TRACKS_REQUESTED = "ArtistTracksRequested";
	/** 추천 후보 다시 계산 요청 (aggregate: USER) */
	public static final String CANDIDATES_REQUESTED = "CandidatesRequested";

	private OutboxEventTypes() {
	}
}
