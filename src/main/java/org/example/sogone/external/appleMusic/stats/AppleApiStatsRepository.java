package org.example.sogone.external.appleMusic.stats;

import java.time.LocalDate;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * apple_api_daily_stats 누적 저장.
 * (날짜, 용도) 행이 없으면 만들고, 있으면 기존 값에 더한다.
 * 평균 응답 시간은 호출 수로 가중 평균: (기존 평균 × 기존 호출 수 + 새 평균 × 새 호출 수) / 전체 호출 수
 * SET 절의 apple_api_daily_stats.컬럼은 모두 "갱신 전" 값을 가리키므로 순서와 상관없이 계산된다
 */
@Repository
@RequiredArgsConstructor
public class AppleApiStatsRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public void accumulate(LocalDate statDate, AppleApiPurpose purpose, AppleApiStatsSnapshot s) {
		String sql = """
			INSERT INTO apple_api_daily_stats (stat_date, purpose, call_count, cache_hit_count, error_429_count,
			                                   error_other_count, circuit_open_count, avg_latency_ms, updated_at)
			VALUES (:statDate, :purpose, :calls, :hits, :error429, :errorOther, :circuitOpen, :avgLatency, now())
			ON CONFLICT (stat_date, purpose) DO UPDATE SET
				avg_latency_ms     = CASE
					WHEN apple_api_daily_stats.call_count + EXCLUDED.call_count = 0 THEN apple_api_daily_stats.avg_latency_ms
					ELSE ((apple_api_daily_stats.avg_latency_ms::bigint * apple_api_daily_stats.call_count
					       + EXCLUDED.avg_latency_ms::bigint * EXCLUDED.call_count)
					      / (apple_api_daily_stats.call_count + EXCLUDED.call_count))::int
				END,
				call_count         = apple_api_daily_stats.call_count + EXCLUDED.call_count,
				cache_hit_count    = apple_api_daily_stats.cache_hit_count + EXCLUDED.cache_hit_count,
				error_429_count    = apple_api_daily_stats.error_429_count + EXCLUDED.error_429_count,
				error_other_count  = apple_api_daily_stats.error_other_count + EXCLUDED.error_other_count,
				circuit_open_count = apple_api_daily_stats.circuit_open_count + EXCLUDED.circuit_open_count,
				updated_at         = now()
			""";
		jdbc.update(sql, new MapSqlParameterSource()
			.addValue("statDate", statDate)
			.addValue("purpose", purpose.name())
			.addValue("calls", Math.toIntExact(s.callCount()))
			.addValue("hits", Math.toIntExact(s.cacheHits()))
			.addValue("error429", Math.toIntExact(s.error429Count()))
			.addValue("errorOther", Math.toIntExact(s.errorOtherCount()))
			.addValue("circuitOpen", Math.toIntExact(s.circuitOpenCount()))
			.addValue("avgLatency", Math.toIntExact(s.avgLatencyMs())));
	}
}
