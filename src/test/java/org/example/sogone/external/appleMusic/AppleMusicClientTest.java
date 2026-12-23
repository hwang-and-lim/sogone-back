package org.example.sogone.external.appleMusic;

import static org.assertj.core.api.Assertions.*;
import static org.example.sogone.external.appleMusic.AppleMusicTestFixtures.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.dto.AppleSearchResponse;
import org.example.sogone.external.appleMusic.dto.AppleTrack;
import org.example.sogone.external.appleMusic.dto.AppleTrackResponse;
import org.example.sogone.external.appleMusic.resilience.AppleMusicGuard;
import org.example.sogone.external.appleMusic.stats.AppleApiStatsCollector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

/**
 * AppleMusicClient의 에러 처리와 DTO → CatalogTrack 변환 확인.
 * AppleMusicApi와 토큰 생성기는 mock으로 바꿔 실제 Apple을 부르지 않는다.
 */
class AppleMusicClientTest {

	private static final String APPLE_ID = "1440857799";

	private AppleMusicApi api;
	private AppleMusicTokenProvider tokenProvider;
	private AppleMusicClient client;

	@BeforeEach
	void setUp() {
		api = mock(AppleMusicApi.class);
		tokenProvider = mock(AppleMusicTokenProvider.class);
		client = new AppleMusicClient(api, tokenProvider, properties("unused"),
			new AppleMusicGuard(fastResilience(), new AppleApiStatsCollector()));
	}

	@Test
	void 곡을_CatalogTrack으로_변환한다() {
		givenTrackReturns(readJson("song.json", AppleTrackResponse.class));

		CatalogTrack track = client.getTrack(APPLE_ID).orElseThrow();

		assertThat(track.appleId()).isEqualTo(APPLE_ID);
		assertThat(track.title()).isEqualTo("테스트 곡");
		assertThat(track.isrc()).isEqualTo("KRA382500001");
		assertThat(track.releaseDate()).isEqualTo(LocalDate.of(2025, 4, 11));
		assertThat(track.genreNames()).containsExactly("K-Pop");   // 포괄 장르 "Music" 제외
		assertThat(track.previewUrl()).endsWith("preview.m4a");
		assertThat(track.artworkBgColor()).isEqualTo("2b2d42");
		assertThat(track.available()).isTrue();

		assertThat(track.album().appleId()).isEqualTo("1440857781");
		assertThat(track.album().upc()).isEqualTo("8800000000001");
		assertThat(track.artists()).extracting(CatalogArtist::appleId)
			.containsExactly("159260351", "159260352");
		assertThat(track.artists().get(1).name()).isNull();       // attributes 없이 온 아티스트
	}

	@Test
	void 곡_조회는_기본_스토어프런트와_언어로_앨범_아티스트를_함께_요청한다() {
		givenTrackReturns(readJson("song.json", AppleTrackResponse.class));

		client.getTrack(APPLE_ID);

		verify(api).track("kr", APPLE_ID, "albums,artists", "ko-KR");
	}

	@Test
	void 없는_곡_404면_빈_결과() {
		givenTrackThrows(clientError(HttpStatus.NOT_FOUND));

		assertThat(client.getTrack(APPLE_ID)).isEmpty();
	}

	@Test
	void 응답의_data가_비어_있으면_빈_결과() {
		givenTrackReturns(new AppleTrackResponse(List.of()));

		assertThat(client.getTrack(APPLE_ID)).isEmpty();
	}

	@Test
	void 인증_401이면_토큰을_다시_만들고_한_번_재시도한다() {
		when(api.track(anyString(), anyString(), anyString(), anyString()))
			.thenThrow(clientError(HttpStatus.UNAUTHORIZED))
			.thenReturn(readJson("song.json", AppleTrackResponse.class));

		Optional<CatalogTrack> track = client.getTrack(APPLE_ID);

		assertThat(track).isPresent();
		verify(tokenProvider, times(1)).invalidate();
		verify(api, times(2)).track(anyString(), anyString(), anyString(), anyString());
	}

	@Test
	void 재시도해도_401이면_멈추고_503() {
		givenTrackThrows(clientError(HttpStatus.UNAUTHORIZED));

		assertErrorCode(() -> client.getTrack(APPLE_ID), ErrorCode.EXTERNAL_API_UNAVAILABLE);
		verify(api, times(2)).track(anyString(), anyString(), anyString(), anyString());
	}

	@Test
	void 요청_한도_429면_전용_예외() {
		givenTrackThrows(clientError(HttpStatus.TOO_MANY_REQUESTS));

		assertThatThrownBy(() -> client.getTrack(APPLE_ID))
			.isInstanceOf(AppleMusicRateLimitException.class);
		verify(tokenProvider, never()).invalidate();
	}

	@Test
	void 서버_오류_5xx면_503() {
		givenTrackThrows(HttpServerErrorException.create(
			HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", new HttpHeaders(), new byte[0], null));

		assertErrorCode(() -> client.getTrack(APPLE_ID), ErrorCode.EXTERNAL_API_UNAVAILABLE);
	}

	@Test
	void 타임아웃이면_503() {
		givenTrackThrows(new ResourceAccessException("Read timed out"));

		assertErrorCode(() -> client.getTrack(APPLE_ID), ErrorCode.EXTERNAL_API_UNAVAILABLE);
	}

	@ParameterizedTest
	@CsvSource({
		"2025-04-11, 2025-04-11",
		"2025-04,    2025-04-01",
		"1999,       1999-01-01",
		"이상한값,     ",
	})
	void 발매일_형식을_날짜로_바꾼다(String appleValue, LocalDate expected) {
		givenTrackReturns(new AppleTrackResponse(List.of(trackWithReleaseDate(appleValue))));

		assertThat(client.getTrack(APPLE_ID).orElseThrow().releaseDate()).isEqualTo(expected);
	}

	@Test
	void 검색_결과를_변환한다() {
		when(api.search(anyString(), anyString(), anyString(), anyInt(), any(), anyString()))
			.thenReturn(readJson("search.json", AppleSearchResponse.class));

		List<CatalogTrack> tracks = client.searchTracks("test", 2, null);

		assertThat(tracks).extracting(CatalogTrack::title).containsExactly("테스트 곡", "판매 중지 곡");
		assertThat(tracks.get(0).album()).isNull();                // 검색 결과에는 relationships가 없음
		assertThat(tracks.get(0).artists()).isEmpty();
		assertThat(tracks.get(1).available()).isFalse();           // playParams 없음
		assertThat(tracks.get(1).previewUrl()).isNull();           // previews 빈 배열
	}

	@Test
	void 검색_개수는_1에서_25_사이로_맞춘다() {
		when(api.search(anyString(), anyString(), anyString(), anyInt(), any(), anyString()))
			.thenReturn(new AppleSearchResponse(null));

		client.searchTracks("test", 100, null);
		client.searchTracks("test", 0, null);

		verify(api).search("kr", "test", "songs", 25, null, "ko-KR");
		verify(api).search("kr", "test", "songs", 1, null, "ko-KR");
	}

	@Test
	void 검색_결과가_없으면_빈_목록() {
		when(api.search(anyString(), anyString(), anyString(), anyInt(), any(), anyString()))
			.thenReturn(new AppleSearchResponse(new AppleSearchResponse.Results(null, null, null)));

		assertThat(client.searchTracks("test", 5, null)).isEmpty();
	}

	// ===== 통합 검색 =====

	@Test
	void 통합_검색은_세_종류를_한_번에_5개씩_요청한다() {
		givenSearchReturns(readJson("search-all.json", AppleSearchResponse.class));

		client.search("하현상");

		verify(api, times(1)).search("kr", "하현상", "songs,albums,artists", 5, null, "ko-KR");
	}

	@Test
	void 통합_검색은_곡_앨범_아티스트를_각각_변환한다() {
		givenSearchReturns(readJson("search-all.json", AppleSearchResponse.class));

		CatalogSearchResult result = client.search("test");

		assertThat(result.tracks()).extracting(CatalogTrack::appleId).containsExactly("1440857799");
		assertThat(result.tracks().get(0).genreNames()).containsExactly("K-Pop");

		assertThat(result.albums()).hasSize(1);
		CatalogAlbum album = result.albums().get(0);
		assertThat(album.appleId()).isEqualTo("1440857781");
		assertThat(album.releaseDate()).isEqualTo(LocalDate.of(2025, 4, 1));
		assertThat(album.single()).isTrue();
		assertThat(album.artworkUrl()).contains("{w}x{h}");

		assertThat(result.artists()).extracting(CatalogArtist::name)
			.containsExactly("테스트 아티스트", "이미지 없는 아티스트");
	}

	@Test
	void 아티스트_이미지가_있으면_URL을_담고_없으면_null() {
		givenSearchReturns(readJson("search-all.json", AppleSearchResponse.class));

		List<CatalogArtist> artists = client.search("test").artists();

		assertThat(artists.get(0).artworkUrl()).isEqualTo("https://is1-ssl.mzstatic.com/image/thumb/artist/{w}x{h}bb.jpg");
		assertThat(artists.get(1).artworkUrl()).isNull();
	}

	@Test
	void 곡_결과가_없어도_아티스트는_그대로_나온다() {
		givenSearchReturns(readJson("search-artists-only.json", AppleSearchResponse.class));

		CatalogSearchResult result = client.search("test");

		assertThat(result.tracks()).isEmpty();
		assertThat(result.albums()).isEmpty();
		assertThat(result.artists()).extracting(CatalogArtist::appleId).containsExactly("159260351");
	}

	@Test
	void 통합_검색_결과가_비어_있으면_세_목록_모두_빈_목록() {
		givenSearchReturns(new AppleSearchResponse(null));

		CatalogSearchResult result = client.search("test");

		assertThat(result.tracks()).isEmpty();
		assertThat(result.albums()).isEmpty();
		assertThat(result.artists()).isEmpty();
	}

	@Test
	void 통합_검색_응답이_404면_빈_결과() {
		when(api.search(anyString(), anyString(), anyString(), anyInt(), any(), anyString()))
			.thenThrow(clientError(HttpStatus.NOT_FOUND));

		assertThat(client.search("test")).isEqualTo(CatalogSearchResult.empty());
	}

	@Test
	void 통합_검색_중_Apple_장애면_503() {
		when(api.search(anyString(), anyString(), anyString(), anyInt(), any(), anyString()))
			.thenThrow(new ResourceAccessException("Read timed out"));

		assertErrorCode(() -> client.search("test"), ErrorCode.EXTERNAL_API_UNAVAILABLE);
	}

	// ===== 도우미 =====

	private void givenSearchReturns(AppleSearchResponse response) {
		when(api.search(anyString(), anyString(), anyString(), anyInt(), any(), anyString())).thenReturn(response);
	}

	private void givenTrackReturns(AppleTrackResponse response) {
		when(api.track(anyString(), anyString(), anyString(), anyString())).thenReturn(response);
	}

	private void givenTrackThrows(RuntimeException e) {
		when(api.track(anyString(), anyString(), anyString(), anyString())).thenThrow(e);
	}

	// 상태 코드별 하위 예외(NotFound, Unauthorized, TooManyRequests)로 만들어진다
	private HttpClientErrorException clientError(HttpStatus status) {
		return HttpClientErrorException.create(status, status.getReasonPhrase(), new HttpHeaders(), new byte[0], null);
	}

	private void assertErrorCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
		assertThatThrownBy(call)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(code);
	}

	private AppleTrack trackWithReleaseDate(String releaseDate) {
		AppleTrack.Attributes attributes = new AppleTrack.Attributes(
			"곡", "아티스트", "앨범", null, releaseDate, null, null, null, null, null,
			List.of(), null, null, List.of(), null);
		return new AppleTrack(APPLE_ID, "songs", attributes, null);
	}
}
