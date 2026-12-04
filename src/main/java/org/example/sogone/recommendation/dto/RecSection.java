package org.example.sogone.recommendation.dto;

/** 홈 추천 섹션. TODAY는 오늘의 추천 노출 기록용 (새로고침 대상 아님) */
public enum RecSection {
	FOR_YOU, SIMILAR_TO, GENRE, COMMUNITY, TODAY;

	/** 후보 테이블(recommendation_candidates)에 쌓는 곡 섹션 */
	public static final java.util.List<RecSection> TRACK_SECTIONS = java.util.List.of(FOR_YOU, SIMILAR_TO, GENRE);
}
