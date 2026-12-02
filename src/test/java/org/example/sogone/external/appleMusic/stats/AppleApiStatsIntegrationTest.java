package org.example.sogone.external.appleMusic.stats;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.example.sogone.external.appleMusic.AppleMusicApi;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.AppleMusicRateLimitException;
import org.example.sogone.external.appleMusic.dto.AppleSearchResponse;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Apple 호출 통계가 apple_api_daily_stats에 용도·날짜별로 쌓이는지 확인 (실제 PostgreSQL + Redis).
 * - AppleMusicClient는 실제 빈(캐시·재시도·통계 포함), HTTP 인터페이스(AppleMusicApi)만 mock
 * - 다른 테스트가 남긴 메모리 통계가 섞이지 않게 시작할 때 한 번 비우고, 테스트마다 다른 날짜 행에 반영한다
 */
class AppleApiStatsIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicApi api;

	@Autowired
	AppleMusicClient client;

	@Autowired
	AppleApiStatsRecorder recorder;

	@Autowired
	AppleApiStatsRepository repository;

	private LocalDate statDate;

	@BeforeEach
	void setUp() {
		recorder.flush(LocalDate.of(1999, 12, 31));   // 이전 테스트가 남긴 값 비우기
		statDate = LocalDate.of(2000, 1, 1).plusDays(ThreadLocalRandom.current().nextInt(0, 3000));
	}

	@Test
	void 호출_수와_캐시_적중이_용도별로_쌓인다() {
		given(api.search(anyString(), anyString(), anyString(), anyInt(), any(), anyString()))
			.willReturn(objectMapper.readValue("{\"results\":{}}", AppleSearchResponse.class));
		String term = "term-" + UUID.randomUUID().toString().substring(0, 8);

		client.search(term);   // Apple 호출
		client.search(term);   // 캐시 적중
		recorder.flush(statDate);

		Map<String, Object> row = row(AppleApiPurpose.SEARCH);
		assertThat(row.get("call_count")).isEqualTo(1);
		assertThat(row.get("cache_hit_count")).isEqualTo(1);
		assertThat(row.get("error_429_count")).isEqualTo(0);
	}

	@Test
	void 요청_한도_429는_재시도마다_호출_수와_429가_함께_쌓인다() {
		given(api.track(anyString(), anyString(), anyString(), anyString()))
			.willThrow(HttpClientErrorException.create(
				HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests", HttpHeaders.EMPTY, new byte[0], null));

		assertThatThrownBy(() -> client.getTrack(String.valueOf(System.nanoTime())))
			.isInstanceOf(AppleMusicRateLimitException.class);
		recorder.flush(statDate);

		Map<String, Object> row = row(AppleApiPurpose.TRACK);
		assertThat(row.get("call_count")).isEqualTo(3);        // 최초 1 + 재시도 2
		assertThat(row.get("error_429_count")).isEqualTo(3);
	}

	@Test
	void 여러_번_반영하면_값을_더하고_평균_응답_시간은_호출_수로_가중_평균한다() {
		// 평균 100ms × 1번, 평균 400ms × 3번 → (100 + 1200) / 4 = 325ms
		repository.accumulate(statDate, AppleApiPurpose.ALBUM, new AppleApiStatsSnapshot(1, 2, 0, 1, 0, 100));
		repository.accumulate(statDate, AppleApiPurpose.ALBUM, new AppleApiStatsSnapshot(3, 1, 1, 0, 2, 1200));

		Map<String, Object> row = row(AppleApiPurpose.ALBUM);
		assertThat(row.get("call_count")).isEqualTo(4);
		assertThat(row.get("cache_hit_count")).isEqualTo(3);
		assertThat(row.get("error_429_count")).isEqualTo(1);
		assertThat(row.get("error_other_count")).isEqualTo(1);
		assertThat(row.get("circuit_open_count")).isEqualTo(2);
		assertThat(row.get("avg_latency_ms")).isEqualTo(325);
	}

	@Test
	void 아무것도_없으면_행을_만들지_않는다() {
		recorder.flush(statDate);

		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(*) FROM apple_api_daily_stats WHERE stat_date = ?", Integer.class, statDate)).isZero();
	}

	private Map<String, Object> row(AppleApiPurpose purpose) {
		return jdbcTemplate.queryForMap(
			"SELECT * FROM apple_api_daily_stats WHERE stat_date = ? AND purpose = ?", statDate, purpose.name());
	}
}
