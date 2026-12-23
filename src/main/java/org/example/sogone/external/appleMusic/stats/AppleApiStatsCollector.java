package org.example.sogone.external.appleMusic.stats;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

import org.springframework.stereotype.Component;

/**
 * Apple 호출 통계를 메모리에 모은다 (요청마다 DB에 쓰지 않기 위해).
 * AppleApiStatsRecorder가 주기적으로 drain()해서 apple_api_daily_stats에 반영한다.
 * LongAdder: 여러 요청 스레드가 동시에 더해도 안전하고 빠른 카운터
 */
@Component
public class AppleApiStatsCollector {
	private final Map<AppleApiPurpose, Counters> counters = new ConcurrentHashMap<>();

	/** 실제 HTTP 시도 1번 (재시도도 각각 1번. Apple 한도를 소모하는 단위) */
	public void recordCall(AppleApiPurpose purpose, long latencyMs) {
		Counters c = of(purpose);
		c.calls.increment();
		c.latencySumMs.add(latencyMs);
	}

	public void record429(AppleApiPurpose purpose) {
		of(purpose).error429.increment();
	}

	/** 429를 뺀 오류 (5xx, 타임아웃, 401, 400 등. 404는 정상 응답으로 보고 세지 않는다) */
	public void recordOtherError(AppleApiPurpose purpose) {
		of(purpose).errorOther.increment();
	}

	/** 서킷이 열려 있어 Apple을 호출하지 않고 막은 횟수 */
	public void recordCircuitOpen(AppleApiPurpose purpose) {
		of(purpose).circuitOpen.increment();
	}

	/**
	 * 지금까지 모은 값을 꺼내고 0부터 다시 센다.
	 * 카운터 묶음을 새 것으로 바꿔 끼우므로, 바꾸는 순간 옛 묶음에 더해지는 극소수 값은 유실될 수 있다 (통계 용도라 허용)
	 */
	public Map<AppleApiPurpose, AppleApiStatsSnapshot> drain() {
		Map<AppleApiPurpose, AppleApiStatsSnapshot> result = new EnumMap<>(AppleApiPurpose.class);
		for (AppleApiPurpose purpose : AppleApiPurpose.values()) {
			Counters old = counters.remove(purpose);
			if (old != null) {
				result.put(purpose, old.snapshot());
			}
		}
		return result;
	}

	private Counters of(AppleApiPurpose purpose) {
		return counters.computeIfAbsent(purpose, p -> new Counters());
	}

	private static final class Counters {
		final LongAdder calls = new LongAdder();
		final LongAdder latencySumMs = new LongAdder();
		final LongAdder error429 = new LongAdder();
		final LongAdder errorOther = new LongAdder();
		final LongAdder circuitOpen = new LongAdder();

		AppleApiStatsSnapshot snapshot() {
			return new AppleApiStatsSnapshot(
				calls.sum(), 0, error429.sum(), errorOther.sum(), circuitOpen.sum(), latencySumMs.sum());
		}
	}
}
