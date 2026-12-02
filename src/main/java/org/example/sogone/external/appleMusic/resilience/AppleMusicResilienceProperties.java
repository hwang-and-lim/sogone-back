package org.example.sogone.external.appleMusic.resilience;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Apple 호출 재시도·서킷 브레이커 설정 (apple.music.resilience.*). 값을 주지 않으면 기본값을 쓴다.
 *
 * @param retry          429·5xx 재시도
 * @param circuitBreaker 실패가 이어질 때 일정 시간 Apple 호출을 막는 서킷 브레이커
 */
@ConfigurationProperties(prefix = "apple.music.resilience")
public record AppleMusicResilienceProperties(
	@DefaultValue Retry retry,
	@DefaultValue CircuitBreaker circuitBreaker
) {
	/**
	 * @param maxAttempts    최초 호출을 포함한 최대 시도 횟수
	 * @param initialBackoff 첫 재시도 전 대기 시간
	 * @param multiplier     지수 백오프 배수 (500ms → 1s → 2s ...)
	 */
	public record Retry(
		@DefaultValue("3") int maxAttempts,
		@DefaultValue("500ms") Duration initialBackoff,
		@DefaultValue("2.0") double multiplier
	) {
	}

	/**
	 * @param slidingWindowSize      실패율을 계산할 최근 호출 수
	 * @param minimumNumberOfCalls   실패율 계산을 시작할 최소 호출 수
	 * @param failureRateThreshold   이 비율(%) 이상 실패하면 서킷을 연다
	 * @param waitDurationInOpenState 서킷이 열린 뒤 Apple 호출을 막는 시간
	 * @param permittedCallsInHalfOpenState 다시 열어 볼 때 시험 삼아 허용할 호출 수
	 */
	public record CircuitBreaker(
		@DefaultValue("20") int slidingWindowSize,
		@DefaultValue("10") int minimumNumberOfCalls,
		@DefaultValue("50") float failureRateThreshold,
		@DefaultValue("30s") Duration waitDurationInOpenState,
		@DefaultValue("3") int permittedCallsInHalfOpenState
	) {
	}
}
