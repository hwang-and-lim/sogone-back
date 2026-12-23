package org.example.sogone.config.cache;

import static org.assertj.core.api.Assertions.*;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.RedisConnectionFailureException;

/**
 * Redis 장애 시나리오: 캐시 조회·저장이 모두 예외를 던져도 @Cacheable 메서드는 정상 응답해야 한다.
 * 실제 Redis를 끄는 대신, 항상 연결 실패 예외를 던지는 캐시로 장애를 재현한다.
 */
class LoggingCacheErrorHandlerTest {

	@Test
	void 캐시가_장애여도_원래_메서드를_호출해_정상_응답한다() {
		try (var context = new AnnotationConfigApplicationContext(BrokenCacheConfig.class)) {
			LookupService service = context.getBean(LookupService.class);

			assertThat(service.find("a")).isEqualTo("value-a");
			assertThat(service.find("a")).isEqualTo("value-a");

			// 캐시가 동작하지 않으므로 매번 원래 메서드(= Apple 호출)를 탄다
			assertThat(service.calls()).isEqualTo(2);
		}
	}

	@Configuration
	@EnableCaching
	static class BrokenCacheConfig implements CachingConfigurer {
		@Bean
		@Override
		public CacheManager cacheManager() {
			SimpleCacheManager manager = new SimpleCacheManager();
			manager.setCaches(java.util.List.of(new BrokenCache("lookup")));
			return manager;
		}

		@Override
		public CacheErrorHandler errorHandler() {
			return new LoggingCacheErrorHandler();
		}

		@Bean
		LookupService lookupService() {
			return new LookupService();
		}
	}

	static class LookupService {
		// CGLIB 프록시는 필드를 복사하지 않으므로 필드 대신 메서드로 읽는다
		private final AtomicInteger calls = new AtomicInteger();

		public int calls() {
			return calls.get();
		}

		@Cacheable("lookup")
		public String find(String key) {
			calls.incrementAndGet();
			return "value-" + key;
		}
	}

	/** Redis 연결이 끊긴 상황을 흉내 내는 캐시 */
	static class BrokenCache extends ConcurrentMapCache {
		BrokenCache(String name) {
			super(name);
		}

		@Override
		public ValueWrapper get(Object key) {
			throw new RedisConnectionFailureException("redis down");
		}

		@Override
		public void put(Object key, Object value) {
			throw new RedisConnectionFailureException("redis down");
		}
	}
}
