package org.example.sogone.external.appleMusic.stats;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;

import org.example.sogone.config.cache.CacheNames;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 메모리에 모은 Apple 호출 통계 + Redis 캐시 적중 수를 주기적으로 apple_api_daily_stats에 반영한다.
 * - 주기: apple.music.stats.flush-interval (기본 1분)
 * - 날짜: 한국 시간 기준 반영 시점의 날짜 (자정 직전 값이 다음 날로 들어가는 정도의 오차는 허용)
 * - 앱 종료 시 남은 값도 반영
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppleApiStatsRecorder {
	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	// 캐시 이름 → 통계 용도 (캐시 적중 수를 용도별로 합친다)
	private static final Map<String, AppleApiPurpose> CACHE_PURPOSES = Map.of(
		CacheNames.APPLE_SEARCH, AppleApiPurpose.SEARCH,
		CacheNames.APPLE_SEARCH_TRACKS, AppleApiPurpose.SEARCH,
		CacheNames.APPLE_SEARCH_TYPE, AppleApiPurpose.SEARCH,
		CacheNames.APPLE_TRACK, AppleApiPurpose.TRACK,
		CacheNames.APPLE_ALBUM, AppleApiPurpose.ALBUM,
		CacheNames.APPLE_ARTIST, AppleApiPurpose.ARTIST,
		CacheNames.APPLE_ARTIST_ALBUMS, AppleApiPurpose.ARTIST
	);

	private final AppleApiStatsCollector collector;
	private final AppleApiStatsRepository repository;
	private final CacheManager cacheManager;
	private final Clock clock = Clock.system(KST);

	@Scheduled(fixedDelayString = "${apple.music.stats.flush-interval:PT1M}",
		initialDelayString = "${apple.music.stats.flush-interval:PT1M}")
	public void flush() {
		flush(LocalDate.now(clock));
	}

	@PreDestroy
	public void flushOnShutdown() {
		try {
			flush();
		} catch (RuntimeException e) {
			log.warn("종료 중 Apple 호출 통계 반영 실패 : {}", e.toString());
		}
	}

	/** 지정한 날짜 행에 반영 (테스트에서 날짜를 고정하기 위해 분리) */
	public void flush(LocalDate statDate) {
		Map<AppleApiPurpose, AppleApiStatsSnapshot> snapshots = new EnumMap<>(collector.drain());
		drainCacheHits().forEach((purpose, hits) -> snapshots.merge(
			purpose,
			new AppleApiStatsSnapshot(0, hits, 0, 0, 0, 0),
			(existing, ignored) -> existing.withCacheHits(existing.cacheHits() + hits)));

		snapshots.forEach((purpose, snapshot) -> {
			if (!snapshot.isEmpty()) {
				repository.accumulate(statDate, purpose, snapshot);
			}
		});
	}

	/** Redis 캐시 통계에서 적중 수를 꺼내고 0으로 되돌린다 (CacheConfig에서 collectStatistics 활성화) */
	private Map<AppleApiPurpose, Long> drainCacheHits() {
		Map<AppleApiPurpose, Long> hits = new EnumMap<>(AppleApiPurpose.class);
		CACHE_PURPOSES.forEach((cacheName, purpose) -> {
			Cache cache = cacheManager.getCache(cacheName);
			if (cache instanceof RedisCache redisCache) {
				long count = redisCache.getStatistics().getHits();
				redisCache.clearStatistics();
				if (count > 0) {
					hits.merge(purpose, count, Long::sum);
				}
			}
		});
		return hits;
	}
}
