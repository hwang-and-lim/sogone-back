package org.example.sogone.external.appleMusic.resilience;

import static org.assertj.core.api.Assertions.*;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicRateLimitException;
import org.example.sogone.external.appleMusic.stats.AppleApiPurpose;
import org.example.sogone.external.appleMusic.stats.AppleApiStatsCollector;
import org.example.sogone.external.appleMusic.stats.AppleApiStatsSnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;

/**
 * 재시도·서킷 브레이커·통계 기록 단위 테스트.
 * 재시도 대기는 1ms로 줄이고, 서킷 테스트만 작은 창(4번 중 50% 실패)으로 서킷이 열리게 만든다.
 */
class AppleMusicGuardTest {
	private static final AppleApiPurpose PURPOSE = AppleApiPurpose.TRACK;

	private final AppleApiStatsCollector stats = new AppleApiStatsCollector();

	@Test
	void 요청_한도_429는_지수_백오프로_재시도하고_끝까지_실패하면_429_예외() {
		AppleMusicGuard guard = guard(3, 100, 100, Duration.ofSeconds(30));
		CountingSupplier request = CountingSupplier.throwing(clientError(HttpStatus.TOO_MANY_REQUESTS));

		assertThatThrownBy(() -> guard.execute(PURPOSE, request))
			.isInstanceOf(AppleMusicRateLimitException.class);

		assertThat(request.calls()).isEqualTo(3);
		AppleApiStatsSnapshot s = stats.drain().get(PURPOSE);
		assertThat(s.callCount()).isEqualTo(3);       // 재시도도 Apple 한도를 쓰므로 각각 1번
		assertThat(s.error429Count()).isEqualTo(3);
	}

	@Test
	void 재시도_중_성공하면_응답을_돌려준다() {
		AppleMusicGuard guard = guard(3, 100, 100, Duration.ofSeconds(30));
		AtomicInteger calls = new AtomicInteger();

		String result = guard.execute(PURPOSE, () -> {
			if (calls.incrementAndGet() == 1) {
				throw HttpServerErrorException.create(
					HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", HttpHeaders.EMPTY, new byte[0], null);
			}
			return "ok";
		});

		assertThat(result).isEqualTo("ok");
		assertThat(calls.get()).isEqualTo(2);
		AppleApiStatsSnapshot s = stats.drain().get(PURPOSE);
		assertThat(s.callCount()).isEqualTo(2);
		assertThat(s.errorOtherCount()).isEqualTo(1);
	}

	@Test
	void 서버_오류_5xx도_재시도한다() {
		AppleMusicGuard guard = guard(3, 100, 100, Duration.ofSeconds(30));
		CountingSupplier request = CountingSupplier.throwing(HttpServerErrorException.create(
			HttpStatus.BAD_GATEWAY, "Bad Gateway", HttpHeaders.EMPTY, new byte[0], null));

		assertThatThrownBy(() -> guard.execute(PURPOSE, request))
			.isInstanceOf(AppleMusicServerException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.EXTERNAL_API_UNAVAILABLE);
		assertThat(request.calls()).isEqualTo(3);
	}

	@Test
	void 타임아웃_400_401_404는_재시도하지_않는다() {
		AppleMusicGuard guard = guard(3, 100, 100, Duration.ofSeconds(30));

		CountingSupplier timeout = CountingSupplier.throwing(new ResourceAccessException("Read timed out"));
		assertThatThrownBy(() -> guard.execute(PURPOSE, timeout)).isInstanceOf(AppleMusicUnavailableException.class);
		assertThat(timeout.calls()).isEqualTo(1);

		CountingSupplier badRequest = CountingSupplier.throwing(clientError(HttpStatus.BAD_REQUEST));
		assertThatThrownBy(() -> guard.execute(PURPOSE, badRequest)).isInstanceOf(BusinessException.class);
		assertThat(badRequest.calls()).isEqualTo(1);

		CountingSupplier unauthorized = CountingSupplier.throwing(clientError(HttpStatus.UNAUTHORIZED));
		assertThatThrownBy(() -> guard.execute(PURPOSE, unauthorized))
			.isInstanceOf(HttpClientErrorException.Unauthorized.class);   // 토큰 재발급은 호출한 쪽 몫
		assertThat(unauthorized.calls()).isEqualTo(1);

		CountingSupplier notFound = CountingSupplier.throwing(clientError(HttpStatus.NOT_FOUND));
		assertThat((Object)guard.execute(PURPOSE, notFound)).isNull();
		assertThat(notFound.calls()).isEqualTo(1);

		// 404는 정상 응답으로 보고 오류로 세지 않는다 (타임아웃·400·401 = 3)
		assertThat(stats.drain().get(PURPOSE).errorOtherCount()).isEqualTo(3);
	}

	@Test
	void 실패가_이어지면_서킷이_열려_Apple을_호출하지_않고_503() {
		// 최근 4번 중 50% 이상 실패하면 열림, 재시도 없음
		AppleMusicGuard guard = guard(1, 4, 4, Duration.ofSeconds(30));
		CountingSupplier request = CountingSupplier.throwing(clientError(HttpStatus.TOO_MANY_REQUESTS));

		for (int i = 0; i < 4; i++) {
			assertThatThrownBy(() -> guard.execute(PURPOSE, request)).isInstanceOf(AppleMusicRateLimitException.class);
		}
		assertThat(guard.circuitState()).isEqualTo(CircuitBreaker.State.OPEN);

		assertThatThrownBy(() -> guard.execute(PURPOSE, request))
			.isInstanceOf(AppleMusicUnavailableException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.EXTERNAL_API_UNAVAILABLE);
		assertThat(request.calls()).isEqualTo(4);   // 열린 뒤에는 호출하지 않음
		assertThat(stats.drain().get(PURPOSE).circuitOpenCount()).isEqualTo(1);
	}

	@Test
	void 대기_시간이_지나면_다시_시험_호출하고_성공하면_서킷이_닫힌다() throws InterruptedException {
		AppleMusicGuard guard = guard(1, 4, 4, Duration.ofMillis(100));
		CountingSupplier failing = CountingSupplier.throwing(clientError(HttpStatus.TOO_MANY_REQUESTS));
		for (int i = 0; i < 4; i++) {
			assertThatThrownBy(() -> guard.execute(PURPOSE, failing)).isInstanceOf(AppleMusicRateLimitException.class);
		}
		assertThat(guard.circuitState()).isEqualTo(CircuitBreaker.State.OPEN);

		Thread.sleep(150);

		assertThat(guard.execute(PURPOSE, () -> "ok")).isEqualTo("ok");   // 반열림 상태의 시험 호출 1번
		assertThat(guard.circuitState()).isEqualTo(CircuitBreaker.State.CLOSED);
	}

	@Test
	void 성공한_호출도_호출_수와_응답_시간이_기록된다() {
		AppleMusicGuard guard = guard(3, 100, 100, Duration.ofSeconds(30));

		guard.execute(AppleApiPurpose.SEARCH, () -> {
			sleep(20);
			return "ok";
		});

		AppleApiStatsSnapshot s = stats.drain().get(AppleApiPurpose.SEARCH);
		assertThat(s.callCount()).isEqualTo(1);
		assertThat(s.avgLatencyMs()).isGreaterThanOrEqualTo(20);
		assertThat(stats.drain()).isEmpty();   // drain 후에는 0부터 다시 센다
	}

	/* ========================= 헬퍼 ========================= */

	private AppleMusicGuard guard(int maxAttempts, int windowSize, int minimumCalls, Duration openWait) {
		return new AppleMusicGuard(new AppleMusicResilienceProperties(
			new AppleMusicResilienceProperties.Retry(maxAttempts, Duration.ofMillis(1), 2.0),
			new AppleMusicResilienceProperties.CircuitBreaker(windowSize, minimumCalls, 50f, openWait, 1)),
			stats);
	}

	private static HttpClientErrorException clientError(HttpStatus status) {
		return HttpClientErrorException.create(status, status.getReasonPhrase(), HttpHeaders.EMPTY, new byte[0], null);
	}

	private static void sleep(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** 호출 횟수를 세면서 항상 같은 예외를 던지는 요청 */
	private record CountingSupplier(AtomicInteger counter, RuntimeException error) implements Supplier<String> {
		static CountingSupplier throwing(RuntimeException error) {
			return new CountingSupplier(new AtomicInteger(), error);
		}

		@Override
		public String get() {
			counter.incrementAndGet();
			throw error;
		}

		int calls() {
			return counter.get();
		}
	}
}
