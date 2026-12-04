package org.example.sogone.recommendation.dto;

/** 추천 피드백: 관심 없어요 · 이미 알아요 (둘 다 추천에서 빠지고, 관심 없어요는 부정 신호로도 쓴다) */
public enum FeedbackType {
	NOT_INTERESTED, ALREADY_KNOWN
}
