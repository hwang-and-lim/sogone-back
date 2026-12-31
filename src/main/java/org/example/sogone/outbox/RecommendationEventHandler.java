package org.example.sogone.outbox;

import java.util.Set;

import org.example.sogone.recommendation.service.CandidateService;
import org.example.sogone.taste.service.TasteProfileService;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 추천 관련 이벤트 (온보딩 완료, 곡 평가 생성·변경, 후보 계산 요청).
 * - 그 사용자의 취향 프로필을 다시 계산
 * - 온보딩 완료면 첫 추천 후보 계산, ★4.5 이상 평가면 "비슷한 곡" 기준이 바뀌므로 후보 다시 계산
 */
@Component
@RequiredArgsConstructor
public class RecommendationEventHandler implements OutboxEventHandler {
	/** ★4.5 */
	static final int SIMILAR_BASE_SCORE = 9;

	private final TasteProfileService tasteProfileService;
	private final CandidateService candidateService;
	private final ObjectMapper objectMapper;

	@Override
	public Set<String> eventTypes() {
		return Set.of(OutboxEventTypes.ONBOARDING_COMPLETED, OutboxEventTypes.RATING_CREATED,
			OutboxEventTypes.RATING_CHANGED, OutboxEventTypes.CANDIDATES_REQUESTED);
	}

	@Override
	public void handle(OutboxEvent event) {
		JsonNode payload = objectMapper.readTree(event.payload());
		long userId = payload.path("userId").asLong();
		tasteProfileService.recompute(userId);
		boolean requested = event.eventType().equals(OutboxEventTypes.ONBOARDING_COMPLETED)
			|| event.eventType().equals(OutboxEventTypes.CANDIDATES_REQUESTED);
		if (requested || payload.path("score").asInt() >= SIMILAR_BASE_SCORE
			&& candidateService.isOnboarded(userId)) {
			candidateService.rebuild(userId);
		}
	}
}
