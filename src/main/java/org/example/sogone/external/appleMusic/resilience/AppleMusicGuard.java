package org.example.sogone.external.appleMusic.resilience;

import java.util.function.Supplier;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicRateLimitException;
import org.example.sogone.external.appleMusic.stats.AppleApiPurpose;
import org.example.sogone.external.appleMusic.stats.AppleApiStatsCollector;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientException;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import lombok.extern.slf4j.Slf4j;

/**
 * Apple HTTP 호출 한 번을 감싸는 보호막.
 *  1) 서킷 브레이커: 429·5xx·타임아웃이 이어지면 서킷을 열어 일정 시간 Apple을 호출하지 않는다 (바로 503)
 *  2) 재시도: 429·5xx만 지수 백오프로 재시도. 401·404·그 밖의 4xx·타임아웃은 재시도하지 않는다
 *  3) 통계: 실제 HTTP 시도마다 호출 수·응답 시간·429·기타 오류, 서킷에 막힌 횟수를 기록
 *  4) 예외 변환: 404 → null, 401 → 원래 예외 그대로(토큰 재발급은 AppleMusicClient가 처리), 나머지 → 503 계열
 *
 * 순서: 서킷 브레이커(바깥) → 재시도 → 실제 호출.
 * 재시도까지 포함한 "논리적 호출 1번"이 서킷 브레이커에 1번으로 기록된다.
 */
@Slf4j
@Component
public class AppleMusicGuard {
	private final CircuitBreaker circuitBreaker;
	private final Retry retry;
	private final AppleApiStatsCollector stats;

	public AppleMusicGuard(AppleMusicResilienceProperties properties, AppleApiStatsCollector stats) {
		this.stats = stats;

		var retryProps = properties.retry();
		this.retry = Retry.of("appleMusic", RetryConfig.custom()
			.maxAttempts(retryProps.maxAttempts())
			.intervalFunction(IntervalFunction.ofExponentialBackoff(
				retryProps.initialBackoff(), retryProps.multiplier()))
			.retryExceptions(AppleMusicRateLimitException.class, AppleMusicServerException.class)
			.build());

		var cbProps = properties.circuitBreaker();
		this.circuitBreaker = CircuitBreaker.of("appleMusic", CircuitBreakerConfig.custom()
			.slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
			.slidingWindowSize(cbProps.slidingWindowSize())
			.minimumNumberOfCalls(cbProps.minimumNumberOfCalls())
			.failureRateThreshold(cbProps.failureRateThreshold())
			.waitDurationInOpenState(cbProps.waitDurationInOpenState())
			.permittedNumberOfCallsInHalfOpenState(cbProps.permittedCallsInHalfOpenState())
			// Apple 쪽 문제만 실패로 센다. 400 같은 우리 요청 오류, 401(토큰), 404는 장애가 아니다
			.recordExceptions(
				AppleMusicRateLimitException.class,
				AppleMusicServerException.class,
				AppleMusicUnavailableException.class)
			.build());

		this.retry.getEventPublisher().onRetry(event ->
			log.warn("Apple Music 재시도 {}회차 ({}ms 후) : {}", event.getNumberOfRetryAttempts(),
				event.getWaitInterval().toMillis(), event.getLastThrowable().toString()));
		this.circuitBreaker.getEventPublisher().onStateTransition(event ->
			log.warn("Apple Music 서킷 상태 변경 : {}", event.getStateTransition()));
	}

	/**
	 * @return Apple 응답. 404면 null
	 * @throws HttpClientErrorException.Unauthorized 401 (호출한 쪽에서 토큰 재발급 후 다시 부른다)
	 * @throws BusinessException                     EXTERNAL_API_UNAVAILABLE 계열 (429·5xx·타임아웃·서킷 열림 등)
	 */
	public <T> T execute(AppleApiPurpose purpose, Supplier<T> request) {
		Supplier<T> withRetry = Retry.decorateSupplier(retry, () -> attempt(purpose, request));
		try {
			return circuitBreaker.executeSupplier(withRetry);
		} catch (CallNotPermittedException e) {
			stats.recordCircuitOpen(purpose);
			log.warn("Apple Music 서킷 열림 → 호출하지 않고 503 ({})", purpose);
			throw new AppleMusicUnavailableException();
		}
	}

	/** 실제 HTTP 시도 1번: 응답 시간을 재고, Apple 오류를 재시도·서킷 판단용 예외로 바꾼다 */
	private <T> T attempt(AppleApiPurpose purpose, Supplier<T> request) {
		long startedAt = System.nanoTime();
		try {
			return request.get();
		} catch (HttpClientErrorException.NotFound e) {
			return null;
		} catch (HttpClientErrorException.Unauthorized e) {
			stats.recordOtherError(purpose);
			throw e;
		} catch (HttpClientErrorException e) {
			if (e.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS) {
				stats.record429(purpose);
				log.warn("Apple Music 429 응답 ({})", purpose);
				throw new AppleMusicRateLimitException();
			}
			stats.recordOtherError(purpose);
			log.error("Apple Music 요청 오류 {} : {}", e.getStatusCode(), e.getResponseBodyAsString());
			throw new BusinessException(ErrorCode.EXTERNAL_API_UNAVAILABLE);
		} catch (HttpServerErrorException e) {
			stats.recordOtherError(purpose);
			log.error("Apple Music 서버 오류 {}", e.getStatusCode());
			throw new AppleMusicServerException();
		} catch (RestClientException e) {
			stats.recordOtherError(purpose);
			log.error("Apple Music 호출 실패 : {}", e.getMessage());
			throw new AppleMusicUnavailableException();
		} finally {
			stats.recordCall(purpose, (System.nanoTime() - startedAt) / 1_000_000);
		}
	}

	/** 테스트·모니터링용 현재 서킷 상태 */
	public CircuitBreaker.State circuitState() {
		return circuitBreaker.getState();
	}
}
