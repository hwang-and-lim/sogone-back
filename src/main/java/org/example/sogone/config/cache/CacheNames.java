package org.example.sogone.config.cache;

import java.time.Duration;
import java.util.Map;

/**
 * Redis 캐시 이름과 TTL.
 * - 캐시 대상은 소곤 모델(CatalogTrack 등)이고, Apple DTO는 캐시하지 않는다
 * - 조회 순서: DB → Redis 캐시 → Apple 호출 → 캐시 저장
 *   (서비스가 DB를 먼저 보고, DB에 없을 때만 AppleMusicClient를 부르므로 캐시는 Apple 호출 앞에만 둔다)
 */
public final class CacheNames {
	public static final String APPLE_SEARCH = "apple:search";               // 통합 검색 (곡·앨범·아티스트)
	public static final String APPLE_SEARCH_TRACKS = "apple:search-tracks"; // 곡만 검색 (더보기)
	public static final String APPLE_SEARCH_TYPE = "apple:search-type";     // 종류 하나만 검색 (곡·앨범·아티스트)
	public static final String APPLE_TRACK = "apple:track";                 // 곡 상세
	public static final String APPLE_ALBUM = "apple:album";                 // 앨범 상세
	public static final String APPLE_ARTIST = "apple:artist";               // 아티스트 상세
	public static final String APPLE_ARTIST_ALBUMS = "apple:artist-albums"; // 디스코그래피 다음 페이지

	/** 캐시별 TTL (이슈 #21 설계: 검색 1시간, 곡 6시간, 앨범 24시간, 아티스트 12시간) */
	public static final Map<String, Duration> TTL = Map.of(
		APPLE_SEARCH, Duration.ofHours(1),
		APPLE_SEARCH_TRACKS, Duration.ofHours(1),
		APPLE_SEARCH_TYPE, Duration.ofHours(1),
		APPLE_TRACK, Duration.ofHours(6),
		APPLE_ALBUM, Duration.ofHours(24),
		APPLE_ARTIST, Duration.ofHours(12),
		APPLE_ARTIST_ALBUMS, Duration.ofHours(12)
	);

	private CacheNames() {
	}
}
