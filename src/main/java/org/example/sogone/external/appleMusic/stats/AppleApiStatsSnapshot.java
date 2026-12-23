package org.example.sogone.external.appleMusic.stats;

/**
 * 한 번의 반영 주기 동안 모인 통계.
 *
 * @param callCount    실제 Apple HTTP 시도 수
 * @param cacheHits    Redis 캐시 적중 수 (Apple을 부르지 않고 응답)
 * @param latencySumMs 응답 시간 합계 (평균 = 합계 / callCount)
 */
public record AppleApiStatsSnapshot(
	long callCount,
	long cacheHits,
	long error429Count,
	long errorOtherCount,
	long circuitOpenCount,
	long latencySumMs
) {
	public AppleApiStatsSnapshot withCacheHits(long hits) {
		return new AppleApiStatsSnapshot(callCount, hits, error429Count, errorOtherCount, circuitOpenCount, latencySumMs);
	}

	public long avgLatencyMs() {
		return callCount == 0 ? 0 : latencySumMs / callCount;
	}

	public boolean isEmpty() {
		return callCount == 0 && cacheHits == 0 && error429Count == 0 && errorOtherCount == 0 && circuitOpenCount == 0;
	}
}
