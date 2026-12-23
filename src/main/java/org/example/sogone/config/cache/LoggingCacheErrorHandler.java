package org.example.sogone.config.cache;

import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.CacheErrorHandler;

import lombok.extern.slf4j.Slf4j;

/**
 * 캐시 에러를 삼키고 로그만 남긴다.
 * 기본 핸들러는 Redis 장애 시 예외를 그대로 던져 @Cacheable 메서드(= Apple 조회)까지 실패시킨다.
 * 이 핸들러를 쓰면 조회 실패는 캐시 미스로, 저장 실패는 무시로 처리되어
 * Redis가 죽어도 Apple을 직접 호출해 정상 응답한다.
 */
@Slf4j
public class LoggingCacheErrorHandler implements CacheErrorHandler {

	@Override
	public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
		log.warn("캐시 조회 실패 → Apple 직접 호출 cache={} key={} : {}", cache.getName(), key, e.toString());
	}

	@Override
	public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
		log.warn("캐시 저장 실패 (무시) cache={} key={} : {}", cache.getName(), key, e.toString());
	}

	@Override
	public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
		log.warn("캐시 삭제 실패 (무시) cache={} key={} : {}", cache.getName(), key, e.toString());
	}

	@Override
	public void handleCacheClearError(RuntimeException e, Cache cache) {
		log.warn("캐시 비우기 실패 (무시) cache={} : {}", cache.getName(), e.toString());
	}
}
