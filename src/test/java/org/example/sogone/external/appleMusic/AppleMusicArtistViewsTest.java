package org.example.sogone.external.appleMusic;

import static org.assertj.core.api.Assertions.*;
import static org.example.sogone.external.appleMusic.AppleMusicTestFixtures.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.util.List;

import org.example.sogone.external.appleMusic.dto.AppleAlbum;
import org.example.sogone.external.appleMusic.dto.AppleArtistResponse;
import org.example.sogone.external.appleMusic.dto.AppleRelationship;
import org.example.sogone.external.appleMusic.resilience.AppleMusicGuard;
import org.example.sogone.external.appleMusic.stats.AppleApiStatsCollector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import tools.jackson.core.type.TypeReference;

/**
 * 아티스트 상세의 Apple 뷰(top-songs, full-albums, similar-artists) 변환과 디스코그래피 다음 페이지.
 */
class AppleMusicArtistViewsTest {
	private AppleMusicApi api;
	private AppleMusicClient client;

	@BeforeEach
	void setUp() {
		api = mock(AppleMusicApi.class);
		client = new AppleMusicClient(api, mock(AppleMusicTokenProvider.class), properties("unused"),
			new AppleMusicGuard(fastResilience(), new AppleApiStatsCollector()));
	}

	@Test
	void 아티스트_뷰를_인기곡_앨범_비슷한_아티스트로_변환한다() {
		given(api.artist(anyString(), anyString(), anyString(), anyString()))
			.willReturn(readJson("artist-views.json", AppleArtistResponse.class));

		CatalogArtistDetail detail = client.getArtist("159260351").orElseThrow();

		assertThat(detail.artist().name()).isEqualTo("테스트 아티스트");
		assertThat(detail.genreNames()).containsExactly("힙합/랩", "음악");
		// 뮤직비디오는 빼고 노래만
		assertThat(detail.topTracks()).extracting(CatalogTrack::appleId).containsExactly("1440857799", "1440857800");
		assertThat(detail.topTracks().get(0).albumName()).isEqualTo("테스트 앨범");
		assertThat(detail.albums()).extracting(CatalogAlbum::appleId).containsExactly("1440857781");
		assertThat(detail.similarArtists()).extracting(CatalogArtist::name).containsExactly("비슷한 가수 1", "비슷한 가수 2");
		assertThat(detail.albumsNextOffset()).isEqualTo(25);
	}

	@Test
	void 아티스트를_요청할_때_뷰_3개를_함께_요청한다() {
		given(api.artist(anyString(), anyString(), anyString(), anyString()))
			.willReturn(readJson("artist-views.json", AppleArtistResponse.class));

		client.getArtist("159260351");

		verify(api).artist("kr", "159260351", "top-songs,full-albums,similar-artists", "ko-KR");
	}

	@Test
	void 뷰가_없으면_목록은_비고_다음_페이지도_없다() {
		given(api.artist(anyString(), anyString(), anyString(), anyString())).willReturn(MAPPER.readValue("""
			{"data":[{"id":"1","type":"artists","attributes":{"name":"뷰 없음"}}]}
			""", AppleArtistResponse.class));

		CatalogArtistDetail detail = client.getArtist("1").orElseThrow();

		assertThat(detail.topTracks()).isEmpty();
		assertThat(detail.albums()).isEmpty();
		assertThat(detail.similarArtists()).isEmpty();
		assertThat(detail.albumsNextOffset()).isNull();
	}

	@Test
	void 디스코그래피_다음_페이지는_offset으로_요청하고_next에서_다음_offset을_꺼낸다() {
		AppleRelationship<AppleAlbum> page = MAPPER.readValue("""
			{"next":"/v1/catalog/kr/artists/1/view/full-albums?offset=50&l=ko-KR",
			 "data":[{"id":"A2","type":"albums","attributes":{"name":"두 번째 페이지 앨범","releaseDate":"2020"}}]}
			""", new TypeReference<AppleRelationship<AppleAlbum>>() {
		});
		given(api.artistFullAlbums(anyString(), anyString(), anyInt(), anyString())).willReturn(page);

		CatalogAlbumPage result = client.getArtistAlbums("1", 25);

		verify(api).artistFullAlbums("kr", "1", 25, "ko-KR");
		assertThat(result.albums()).extracting(CatalogAlbum::title).containsExactly("두 번째 페이지 앨범");
		assertThat(result.nextOffset()).isEqualTo(50);
	}

	@Test
	void 마지막_페이지면_다음_offset이_null이고_없는_아티스트면_빈_페이지() {
		given(api.artistFullAlbums(anyString(), eq("last"), anyInt(), anyString())).willReturn(
			new AppleRelationship<>(List.of(), null));
		given(api.artistFullAlbums(anyString(), eq("none"), anyInt(), anyString())).willThrow(
			HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found", HttpHeaders.EMPTY, new byte[0], null));

		assertThat(client.getArtistAlbums("last", 25).nextOffset()).isNull();
		assertThat(client.getArtistAlbums("none", 0)).isEqualTo(CatalogAlbumPage.empty());
	}
}
