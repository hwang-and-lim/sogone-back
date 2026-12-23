package org.example.sogone.external.appleMusic;

import static org.assertj.core.api.Assertions.*;
import static org.example.sogone.external.appleMusic.AppleMusicTestFixtures.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.util.UUID;

import org.example.sogone.config.cache.CacheNames;
import org.example.sogone.external.appleMusic.dto.AppleAlbumResponse;
import org.example.sogone.external.appleMusic.dto.AppleArtistResponse;
import org.example.sogone.external.appleMusic.dto.AppleSearchResponse;
import org.example.sogone.external.appleMusic.dto.AppleTrackResponse;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Apple 조회 결과 Redis 캐시 통합 테스트 (Testcontainers Redis).
 * - AppleMusicClient는 실제 빈(캐시 프록시 포함)을 쓰고, 그 아래 HTTP 인터페이스(AppleMusicApi)만 mock으로 바꿔
 *   "Apple을 몇 번 호출했는지"로 캐시 동작을 확인한다
 * - 같은 Redis를 다른 테스트와 함께 쓰므로 검색어·id를 테스트마다 무작위로 만든다
 */
class AppleMusicCacheIntegrationTest extends IntegrationTestSupport {
	private static final String KEY_PREFIX = "sogone:cache:v1:kr:ko-KR:";

	@MockitoBean
	AppleMusicApi api;

	@Autowired
	AppleMusicClient client;

	/* ========================= 검색 ========================= */

	@Test
	void 같은_검색어는_캐시에서_응답하고_Apple을_다시_호출하지_않는다() {
		givenSearchReturns("search-all.json");
		String term = uniqueTerm();

		CatalogSearchResult first = client.search(term);
		CatalogSearchResult second = client.search(term);

		assertThat(second).isEqualTo(first);   // JSON 왕복(LocalDate 포함) 후에도 같은 값
		verify(api, times(1)).search(anyString(), anyString(), anyString(), anyInt(), any(), anyString());
	}

	@Test
	void 검색어는_앞뒤_공백과_대소문자를_무시하고_같은_캐시를_쓴다() {
		givenSearchReturns("search-all.json");
		String term = uniqueTerm();

		client.search(term);
		client.search("  " + term.toUpperCase() + " ");

		verify(api, times(1)).search(anyString(), anyString(), anyString(), anyInt(), any(), anyString());
	}

	@Test
	void 검색_캐시는_1시간_TTL로_저장된다() {
		givenSearchReturns("search-all.json");
		String term = uniqueTerm();

		client.search(term);

		assertTtl(CacheNames.APPLE_SEARCH + "::" + term, 3600);
	}

	@Test
	void 곡_검색은_limit과_offset이_다르면_다른_캐시를_쓴다() {
		givenSearchReturns("search.json");
		String term = uniqueTerm();

		client.searchTracks(term, 5, null);
		client.searchTracks(term, 5, null);   // 캐시
		client.searchTracks(term, 5, 5);      // offset 다름 → Apple 호출

		verify(api, times(2)).search(anyString(), anyString(), anyString(), anyInt(), any(), anyString());
		assertTtl(CacheNames.APPLE_SEARCH_TRACKS + "::" + term + ":5:0", 3600);
	}

	@Test
	void 캐시가_만료되면_Apple을_다시_호출한다() {
		givenSearchReturns("search-all.json");
		String term = uniqueTerm();
		client.search(term);

		// TTL 만료를 키 삭제로 재현
		redisTemplate.delete(KEY_PREFIX + CacheNames.APPLE_SEARCH + "::" + term);
		client.search(term);

		verify(api, times(2)).search(anyString(), anyString(), anyString(), anyInt(), any(), anyString());
	}

	/* ========================= 상세 ========================= */

	@Test
	void 곡_상세는_6시간_캐시된다() {
		given(api.track(anyString(), anyString(), anyString(), anyString()))
			.willReturn(readJson("song.json", AppleTrackResponse.class));
		String id = uniqueId();

		CatalogTrack first = client.getTrack(id).orElseThrow();
		CatalogTrack second = client.getTrack(id).orElseThrow();

		assertThat(second).isEqualTo(first);
		verify(api, times(1)).track(anyString(), eq(id), anyString(), anyString());
		assertTtl(CacheNames.APPLE_TRACK + "::" + id, 6 * 3600);
	}

	@Test
	void 없는_곡_404는_캐시하지_않는다() {
		given(api.track(anyString(), anyString(), anyString(), anyString()))
			.willThrow(HttpClientErrorException.create(
				HttpStatus.NOT_FOUND, "Not Found", HttpHeaders.EMPTY, new byte[0], null));
		String id = uniqueId();

		assertThat(client.getTrack(id)).isEmpty();
		assertThat(client.getTrack(id)).isEmpty();

		verify(api, times(2)).track(anyString(), eq(id), anyString(), anyString());
		assertThat(redisTemplate.hasKey(KEY_PREFIX + CacheNames.APPLE_TRACK + "::" + id)).isFalse();
	}

	@Test
	void 앨범_상세는_24시간_캐시된다() {
		given(api.album(anyString(), anyString(), anyString(), anyString()))
			.willReturn(MAPPER.readValue(ALBUM_JSON, AppleAlbumResponse.class));
		String id = uniqueId();

		CatalogAlbumDetail first = client.getAlbum(id).orElseThrow();
		CatalogAlbumDetail second = client.getAlbum(id).orElseThrow();

		assertThat(second).isEqualTo(first);
		assertThat(second.tracks()).hasSize(1);
		verify(api, times(1)).album(anyString(), eq(id), anyString(), anyString());
		assertTtl(CacheNames.APPLE_ALBUM + "::" + id, 24 * 3600);
	}

	@Test
	void 아티스트_상세는_12시간_캐시된다() {
		given(api.artist(anyString(), anyString(), anyString(), anyString()))
			.willReturn(MAPPER.readValue(ARTIST_JSON, AppleArtistResponse.class));
		String id = uniqueId();

		CatalogArtistDetail first = client.getArtist(id).orElseThrow();
		CatalogArtistDetail second = client.getArtist(id).orElseThrow();

		assertThat(second).isEqualTo(first);
		assertThat(second.albums()).hasSize(1);
		verify(api, times(1)).artist(anyString(), eq(id), anyString(), anyString());
		assertTtl(CacheNames.APPLE_ARTIST + "::" + id, 12 * 3600);
	}

	/* ========================= 헬퍼 ========================= */

	private void givenSearchReturns(String file) {
		given(api.search(anyString(), anyString(), anyString(), anyInt(), any(), anyString()))
			.willReturn(readJson(file, AppleSearchResponse.class));
	}

	/** TTL이 설정값 이하이고, 방금 저장했으므로 거의 줄지 않았는지 확인 */
	private void assertTtl(String keyWithoutPrefix, long expectedSeconds) {
		Long ttl = redisTemplate.getExpire(KEY_PREFIX + keyWithoutPrefix);
		assertThat(ttl).isBetween(expectedSeconds - 60, expectedSeconds);
	}

	private String uniqueTerm() {
		return "term-" + UUID.randomUUID().toString().substring(0, 8);
	}

	private String uniqueId() {
		return String.valueOf(System.nanoTime());
	}

	private static final String ALBUM_JSON = """
		{"data":[{"id":"1440857781","type":"albums","attributes":{
		  "name":"테스트 앨범","artistName":"테스트 아티스트","releaseDate":"2025-04-11",
		  "trackCount":1,"isSingle":true,"genreNames":["K-Pop"],
		  "artwork":{"url":"https://example.com/{w}x{h}bb.jpg","bgColor":"2b2d42"}},
		 "relationships":{
		  "artists":{"data":[{"id":"159260351","type":"artists","attributes":{"name":"테스트 아티스트"}}]},
		  "tracks":{"data":[
		   {"id":"1440857799","type":"songs","attributes":{"name":"테스트 곡","artistName":"테스트 아티스트",
		    "releaseDate":"2025-04-11","durationInMillis":245000,"trackNumber":1,"genreNames":["K-Pop"]}},
		   {"id":"999","type":"music-videos","attributes":{"name":"뮤직비디오"}}]}}}]}
		""";

	private static final String ARTIST_JSON = """
		{"data":[{"id":"159260351","type":"artists","attributes":{
		  "name":"테스트 아티스트","genreNames":["힙합/랩"],
		  "artwork":{"url":"https://example.com/artist/{w}x{h}bb.jpg"}},
		 "views":{"full-albums":{"next":"/v1/catalog/kr/artists/159260351/view/full-albums?offset=25",
		   "data":[{"id":"1440857781","type":"albums","attributes":{
		    "name":"테스트 앨범","artistName":"테스트 아티스트","releaseDate":"2025-04","genreNames":["K-Pop"]}}]}}}]}
		""";
}
