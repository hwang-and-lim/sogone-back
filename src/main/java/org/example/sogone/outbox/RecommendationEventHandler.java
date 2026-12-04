package org.example.sogone.outbox;

import java.util.Set;

import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * 추천 관련 이벤트 (온보딩 완료, 곡 평가 생성·변경).
 * 지금은 기록·발행만 하고, 추천 후보 계산·갱신은 취향 프로필(#60)·추천(#61)에서 이 처리기에 붙인다
 */
@Slf4j
@Component
public class RecommendationEventHandler implements OutboxEventHandler {

	@Override
	public Set<String> eventTypes() {
		return Set.of(OutboxEventTypes.ONBOARDING_COMPLETED, OutboxEventTypes.RATING_CREATED,
			OutboxEventTypes.RATING_CHANGED);
	}

	@Override
	public void handle(OutboxEvent event) {
		log.debug("추천 이벤트 수신 (처리는 #60·#61): type={}, aggregateId={}", event.eventType(), event.aggregateId());
	}
}
