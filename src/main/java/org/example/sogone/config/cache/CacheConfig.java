package org.example.sogone.config.cache;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.example.sogone.external.appleMusic.AppleMusicProperties;
import org.example.sogone.external.appleMusic.CatalogAlbumDetail;
import org.example.sogone.external.appleMusic.CatalogAlbumPage;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.CatalogSearchResult;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;

/**
 * Redis 캐시 설정 (Spring Cache 추상화).
 * - 캐시별 TTL: CacheNames.TTL
 * - 값 직렬화: 캐시마다 타입을 고정한 JSON (클래스 이름을 저장하지 않아 패키지 이동에도 안전)
 * - 키: "sogone:cache:v1:{storefront}:{language}:{캐시 이름}::{키}"
 *   스토어프런트·언어가 바뀌면 다른 결과이므로 키에 포함. 모델 구조가 바뀌면 v1 → v2로 올려 옛 캐시를 버린다
 * - null(= Apple 404, Optional.empty)은 캐시하지 않는다 (@Cacheable의 unless와 함께 이중 방어)
 * - Redis 장애 시 LoggingCacheErrorHandler가 예외를 삼켜 Apple 직접 호출로 동작
 * - immediateWrites: Spring Data Redis 4는 기본적으로 캐시 저장을 기다리지 않는다(비동기).
 *   그러면 저장이 끝나기 전 같은 요청이 캐시를 못 찾고 Apple을 또 호출할 수 있어, 저장 완료까지 기다리게 한다
 */
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {
	private static final String KEY_VERSION = "v1";

	@Bean
	public CacheManager cacheManager(
		RedisConnectionFactory connectionFactory,
		ObjectMapper objectMapper,
		AppleMusicProperties appleMusicProperties
	) {
		String prefix = "sogone:cache:%s:%s:%s:".formatted(
			KEY_VERSION, appleMusicProperties.storefront(), appleMusicProperties.language());

		RedisCacheConfiguration base = RedisCacheConfiguration.defaultCacheConfig()
			.disableCachingNullValues()
			.computePrefixWith(cacheName -> prefix + cacheName + "::");

		// 캐시 이름 → 저장되는 값의 타입 (Optional은 Spring Cache가 풀어서 안의 값만 저장한다)
		Map<String, JavaType> valueTypes = Map.of(
			CacheNames.APPLE_SEARCH, objectMapper.constructType(CatalogSearchResult.class),
			CacheNames.APPLE_SEARCH_TYPE, objectMapper.constructType(CatalogSearchResult.class),
			CacheNames.APPLE_SEARCH_TRACKS,
			objectMapper.getTypeFactory().constructCollectionType(List.class, CatalogTrack.class),
			CacheNames.APPLE_TRACK, objectMapper.constructType(CatalogTrack.class),
			CacheNames.APPLE_ALBUM, objectMapper.constructType(CatalogAlbumDetail.class),
			CacheNames.APPLE_ARTIST, objectMapper.constructType(CatalogArtistDetail.class),
			CacheNames.APPLE_ARTIST_ALBUMS, objectMapper.constructType(CatalogAlbumPage.class)
		);

		Map<String, RedisCacheConfiguration> configs = new HashMap<>();
		CacheNames.TTL.forEach((name, ttl) -> configs.put(name, base
			.entryTtl(ttl)
			.serializeValuesWith(SerializationPair.fromSerializer(
				new JacksonJsonRedisSerializer<>(objectMapper, valueTypes.get(name))))));

		RedisCacheWriter cacheWriter = RedisCacheWriter.create(connectionFactory,
			writer -> writer.immediateWrites().collectStatistics());   // 적중 수 → 호출 통계(cache_hit_count)

		return RedisCacheManager.builder(cacheWriter)
			.cacheDefaults(base)
			.withInitialCacheConfigurations(configs)
			.disableCreateOnMissingCache()   // 오타 난 캐시 이름은 TTL 없는 캐시를 만들지 않고 바로 실패
			.build();
	}

	@Override
	public CacheErrorHandler errorHandler() {
		return new LoggingCacheErrorHandler();
	}
}
