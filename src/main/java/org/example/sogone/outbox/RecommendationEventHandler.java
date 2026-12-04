package org.example.sogone.outbox;

import java.util.Set;

import org.example.sogone.taste.service.TasteProfileService;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 추천 관련 이벤트 (온보딩 완료, 곡 평가 생성·변경).
 * 그 사용자의 취향 프로필만 다시 계산한다. 추천 후보 갱신은 #61에서 붙인다
 */
@Component
@RequiredArgsConstructor
public class RecommendationEventHandler implements OutboxEventHandler {
	private final TasteProfileService tasteProfileService;
	private final ObjectMapper objectMapper;

	@Override
	public Set<String> eventTypes() {
		return Set.of(OutboxEventTypes.ONBOARDING_COMPLETED, OutboxEventTypes.RATING_CREATED,
			OutboxEventTypes.RATING_CHANGED);
	}

	@Override
	public void handle(OutboxEvent event) {
		long userId = objectMapper.readTree(event.payload()).path("userId").asLong();
		tasteProfileService.recompute(userId);
	}
}
