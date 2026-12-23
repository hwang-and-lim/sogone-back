package org.example.sogone.music;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogAlbumDetail;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.repository.RatingQueryRepository;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 앨범 상세 API (GET /api/albums/{appleId}) 통합 테스트.
 * - 앨범 별점(album_stats)·내 앨범 평가(album_ratings)·바로가기 링크
 * - 수록곡마다 별점(track_stats)·내 별점(track_ratings)을 곡 수와 상관없이 한 번에 조회
 */
class AlbumDetailApiIntegrationTest extends IntegrationTestSupport {
	private static final String ALBUM_TITLE = "바깥";
	private static final String ARTIST = "온정원";
	private static final String ALBUM_URL = "https://music.apple.com/kr/album/test/1440857781";

	@MockitoBean
	AppleMusicClient appleMusicClient;

	@MockitoSpyBean
	RatingQueryRepository ratingQueryRepository;

	private String albumId;
	private List<String> trackIds;

	@BeforeEach
	void setUp() {
		long seed = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		albumId = "AL" + seed;
		trackIds = List.of("T1" + seed, "T2" + seed, "T3" + seed);
		given(appleMusicClient.getAlbum(anyString())).willReturn(Optional.of(albumDetail(seed)));
	}

	@Test
	void 비로그인_조회는_별점이_비어_있고_내_별점은_null() throws Exception {
		getAlbum(null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.partial").value(false))
			.andExpect(jsonPath("$.data.rating.average").value(nullValue()))
			.andExpect(jsonPath("$.data.rating.count").value(0))
			.andExpect(jsonPath("$.data.rating.histogram", hasSize(10)))
			.andExpect(jsonPath("$.data.myRating").value(nullValue()))
			.andExpect(jsonPath("$.data.tracks", hasSize(3)))
			.andExpect(jsonPath("$.data.tracks[*].rating.count", everyItem(is(0))))
			.andExpect(jsonPath("$.data.tracks[0].rating.average").value(nullValue()))
			.andExpect(jsonPath("$.data.tracks[*].myScore", everyItem(nullValue())));
	}

	@Test
	void 앨범_바로가기_링크는_앨범_URL과_앨범_제목_검색_링크() throws Exception {
		String body = getAlbum(null).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(List.of(body.indexOf("\"youtubeMusic\""), body.indexOf("\"melon\""),
			body.indexOf("\"appleMusic\""), body.indexOf("\"spotify\""))).isSorted();

		getAlbum(null)
			.andExpect(jsonPath("$.data.links.appleMusic").value(ALBUM_URL))
			.andExpect(jsonPath("$.data.links.youtubeMusic").value(
				"https://music.youtube.com/search?q=%EB%B0%94%EA%B9%A5+%EC%98%A8%EC%A0%95%EC%9B%90"))
			.andExpect(jsonPath("$.data.links.spotify").value(
				"https://open.spotify.com/search/%EB%B0%94%EA%B9%A5%20%EC%98%A8%EC%A0%95%EC%9B%90"));
	}

	@Test
	void 앨범_별점과_수록곡별_별점이_함께_온다() throws Exception {
		getAlbum(null).andExpect(status().isOk());   // 저장
		// 앨범: 별점 8, 9 → 평균 8.5 → 화면값 4.3 (4.25 반올림)
		jdbcTemplate.update("""
			INSERT INTO album_stats (album_id, rating_count, rating_sum, rating_hist, review_count)
			SELECT id, 2, 17, ARRAY[0,0,0,0,0,0,0,1,1,0], 1 FROM albums WHERE apple_id = ?
			""", albumId);
		// 1번 곡: 별점 10 × 3 → 5.0 / 2번 곡: 별점 4, 6 → 2.5 / 3번 곡: 평가 없음
		insertTrackStats(trackIds.get(0), 3, 30);
		insertTrackStats(trackIds.get(1), 2, 10);

		getAlbum(null)
			.andExpect(jsonPath("$.data.rating.average").value(4.3))
			.andExpect(jsonPath("$.data.rating.count").value(2))
			.andExpect(jsonPath("$.data.rating.reviewCount").value(1))
			.andExpect(jsonPath("$.data.rating.histogram").value(contains(0, 0, 0, 0, 0, 0, 0, 1, 1, 0)))
			.andExpect(jsonPath("$.data.tracks[0].rating.average").value(5.0))
			.andExpect(jsonPath("$.data.tracks[0].rating.count").value(3))
			.andExpect(jsonPath("$.data.tracks[1].rating.average").value(2.5))
			.andExpect(jsonPath("$.data.tracks[2].rating.average").value(nullValue()))
			.andExpect(jsonPath("$.data.tracks[2].rating.count").value(0));
	}

	@Test
	void 로그인하면_내_앨범_평가와_수록곡별_내_별점이_온다() throws Exception {
		String email = uniqueEmail();
		String token = data(signup(email, "IOS")).path("accessToken").asString();
		Long userId = jdbcTemplate.queryForObject(
			"SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, email);
		getAlbum(token).andExpect(status().isOk());   // 저장

		jdbcTemplate.update("""
			INSERT INTO album_ratings (user_id, album_id, score, review, is_public)
			SELECT ?, id, 8, '처음부터 끝까지', false FROM albums WHERE apple_id = ?
			""", userId, albumId);
		insertMyScore(userId, trackIds.get(0), 9);
		insertMyScore(userId, trackIds.get(2), 4);

		getAlbum(token)
			.andExpect(jsonPath("$.data.myRating.score").value(8))
			.andExpect(jsonPath("$.data.myRating.review").value("처음부터 끝까지"))
			.andExpect(jsonPath("$.data.myRating.isPublic").value(false))
			.andExpect(jsonPath("$.data.tracks[0].myScore").value(9))
			.andExpect(jsonPath("$.data.tracks[1].myScore").value(nullValue()))
			.andExpect(jsonPath("$.data.tracks[2].myScore").value(4));
		getAlbum(null).andExpect(jsonPath("$.data.tracks[0].myScore").value(nullValue()));
	}

	@Test
	void 수록곡_별점은_곡마다_조회하지_않고_한_번에_조회한다() throws Exception {
		String token = data(signup(uniqueEmail(), "IOS")).path("accessToken").asString();

		getAlbum(token).andExpect(status().isOk());

		// 수록곡 3곡이지만 별점·내 별점 조회는 각각 1번
		verify(ratingQueryRepository, times(1)).findTrackRatingSummaries(argThat(ids -> ids.size() == 3));
		verify(ratingQueryRepository, times(1)).findMyTrackScores(anyLong(), argThat(ids -> ids.size() == 3));
		verify(ratingQueryRepository, never()).findTrackRating(anyLong());
		verify(ratingQueryRepository, never()).findMyTrackRating(any(), anyLong());
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions getAlbum(String token) throws Exception {
		var request = get("/api/albums/{appleId}", albumId);
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
		return mockMvc.perform(request);
	}

	private void insertTrackStats(String trackAppleId, int count, int sum) {
		jdbcTemplate.update("""
			INSERT INTO track_stats (track_id, rating_count, rating_sum)
			SELECT id, ?, ? FROM tracks WHERE apple_id = ?
			""", count, sum, trackAppleId);
	}

	private void insertMyScore(Long userId, String trackAppleId, int score) {
		jdbcTemplate.update("""
			INSERT INTO track_ratings (user_id, track_id, score)
			SELECT ?, id, ? FROM tracks WHERE apple_id = ?
			""", userId, score, trackAppleId);
	}

	private CatalogAlbumDetail albumDetail(long seed) {
		CatalogAlbum album = new CatalogAlbum(albumId, ALBUM_TITLE, ARTIST, LocalDate.of(2025, 4, 11),
			"포크앤", "℗ 2025 포크앤", null, 3, false, List.of("K-Pop"), ALBUM_URL, null, "2b2d42");
		List<CatalogTrack> tracks = List.of(
			albumTrack(trackIds.get(0), "늦은 오후의 창", 1),
			albumTrack(trackIds.get(1), "바깥", 2),
			albumTrack(trackIds.get(2), "돌아오는 길", 3));
		return new CatalogAlbumDetail(album, List.of(new CatalogArtist("AR" + seed, ARTIST, null, null)), tracks);
	}

	private CatalogTrack albumTrack(String id, String title, int trackNumber) {
		return new CatalogTrack(id, null, title, ARTIST, ALBUM_TITLE, 200_000L, LocalDate.of(2025, 4, 11),
			null, null, 1, trackNumber, List.of("K-Pop"), null, null, null, null, true, null, List.of());
	}
}
