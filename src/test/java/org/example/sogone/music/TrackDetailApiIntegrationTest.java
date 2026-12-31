package org.example.sogone.music;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.security.jwt.JwtProperties;
import org.example.sogone.security.jwt.JwtTokenProvider;
import org.example.sogone.support.IntegrationTestSupport;
import org.example.sogone.user.entity.type.Role;
import org.example.sogone.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 곡 상세 API (GET /api/tracks/{appleId}) 통합 테스트.
 * - 공개 API: 토큰 없이 호출 가능, 토큰이 있으면 내 별점 포함, 잘못된 토큰이면 401
 * - 바로가기 링크 4개, 별점 통계(track_stats), 내 별점(track_ratings)
 * Apple은 AppleMusicClient mock으로 고정한다.
 */
class TrackDetailApiIntegrationTest extends IntegrationTestSupport {
	private static final String TITLE = "늦은 오후의 창";
	private static final String ARTIST = "온정원";
	private static final String APPLE_URL = "https://music.apple.com/kr/album/test/1440857781?i=1440857799";

	@MockitoBean
	AppleMusicClient appleMusicClient;

	@Autowired
	JwtProperties jwtProperties;

	private String trackId;

	@BeforeEach
	void setUp() {
		long seed = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		trackId = String.valueOf(seed);
		given(appleMusicClient.getTrack(anyString())).willReturn(Optional.of(catalogTrack(seed)));
	}

	/* ========================= 공개 API ========================= */

	@Test
	void 토큰_없이_곡_상세를_조회하면_내_별점_없이_200() throws Exception {
		getTrack(null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.appleId").value(trackId))
			.andExpect(jsonPath("$.data.myRating").value(nullValue()))
			.andExpect(jsonPath("$.data.partial").value(false))
			.andExpect(jsonPath("$.data.available").value(true));
	}

	@Test
	void 잘못된_토큰을_보내면_공개_API라도_401_INVALID_TOKEN() throws Exception {
		getTrack("not-a-jwt")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("INVALID_TOKEN"));
	}

	@Test
	void 만료된_토큰을_보내면_공개_API라도_401_TOKEN_EXPIRED() throws Exception {
		// 앱이 refresh 후 다시 요청하도록, 조용히 비로그인으로 처리하지 않는다
		JwtProperties expired = new JwtProperties();
		expired.setSecretKey(jwtProperties.getSecretKey());
		expired.setAccessExpiration(Duration.ofMinutes(-1));
		User user = User.builder().nickname("tester").build();
		ReflectionTestUtils.setField(user, "id", 1L);
		ReflectionTestUtils.setField(user, "role", Role.USER);
		String token = new JwtTokenProvider(expired).generateAccessToken(user);

		getTrack(token)
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("TOKEN_EXPIRED"));
	}

	@Test
	void 앨범_아티스트_조회도_공개다() throws Exception {
		given(appleMusicClient.getAlbum(anyString())).willReturn(Optional.empty());
		given(appleMusicClient.getArtist(anyString())).willReturn(Optional.empty());

		// 인증에서 막히면 401, 통과하면 대상이 없어서 404
		mockMvc.perform(get("/api/albums/{id}", "none-" + trackId)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/artists/{id}", "none-" + trackId)).andExpect(status().isNotFound());
	}

	@Test
	void 공개는_GET만이고_다른_메서드는_로그인이_필요하다() throws Exception {
		mockMvc.perform(put("/api/artists/{id}/follow", trackId))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("UNAUTHORIZED"));
	}

	/* ========================= 바로가기 링크 ========================= */

	@Test
	void 바로가기_링크_4개가_버튼_순서대로_온다() throws Exception {
		String body = getTrack(null).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

		// JSON 필드 순서 = 화면 버튼 순서 (유튜브 뮤직·멜론·애플 뮤직·스포티파이)
		int youtube = body.indexOf("\"youtubeMusic\"");
		int melon = body.indexOf("\"melon\"");
		int apple = body.indexOf("\"appleMusic\"");
		int spotify = body.indexOf("\"spotify\"");
		org.assertj.core.api.Assertions.assertThat(List.of(youtube, melon, apple, spotify)).isSorted();

		getTrack(null)
			.andExpect(jsonPath("$.data.links.appleMusic").value(APPLE_URL))
			.andExpect(jsonPath("$.data.links.youtubeMusic").value(
				"https://music.youtube.com/search?q=%EB%8A%A6%EC%9D%80+%EC%98%A4%ED%9B%84%EC%9D%98+%EC%B0%BD+%EC%98%A8%EC%A0%95%EC%9B%90"))
			.andExpect(jsonPath("$.data.links.melon").value(
				"https://www.melon.com/search/total/index.htm?q=%EB%8A%A6%EC%9D%80+%EC%98%A4%ED%9B%84%EC%9D%98+%EC%B0%BD+%EC%98%A8%EC%A0%95%EC%9B%90"))
			// 스포티파이는 검색어가 경로에 들어가므로 공백이 %20
			.andExpect(jsonPath("$.data.links.spotify").value(
				"https://open.spotify.com/search/%EB%8A%A6%EC%9D%80%20%EC%98%A4%ED%9B%84%EC%9D%98%20%EC%B0%BD%20%EC%98%A8%EC%A0%95%EC%9B%90"));
	}

	@Test
	void 판매_중지된_곡은_링크와_미리듣기가_null이다() throws Exception {
		getTrack(null).andExpect(status().isOk());   // 저장
		jdbcTemplate.update("UPDATE tracks SET available = false WHERE apple_id = ?", trackId);

		getTrack(null)
			.andExpect(jsonPath("$.data.available").value(false))
			.andExpect(jsonPath("$.data.links").value(nullValue()))
			.andExpect(jsonPath("$.data.previewUrl").value(nullValue()))
			.andExpect(jsonPath("$.data.title").value(TITLE));   // 곡 정보는 그대로
	}

	/* ========================= 별점 ========================= */

	@Test
	void 평가가_없으면_평균은_null이고_나머지는_0() throws Exception {
		getTrack(null)
			.andExpect(jsonPath("$.data.rating.average").value(nullValue()))
			.andExpect(jsonPath("$.data.rating.count").value(0))
			.andExpect(jsonPath("$.data.rating.reviewCount").value(0))
			.andExpect(jsonPath("$.data.rating.histogram", hasSize(10)))
			.andExpect(jsonPath("$.data.rating.histogram[*]", everyItem(is(0))));
	}

	@Test
	void 별점_통계는_화면값_평균과_1부터_10까지_히스토그램으로_온다() throws Exception {
		getTrack(null).andExpect(status().isOk());   // 저장
		// 별점 6, 8, 8, 9 → 합 31, 4개 → 평균 7.75 → 화면값 3.875 → 3.9
		jdbcTemplate.update("""
			INSERT INTO track_stats (track_id, rating_count, rating_sum, rating_hist, review_count)
			SELECT id, 4, 31, ARRAY[0,0,0,0,0,1,0,2,1,0], 2 FROM tracks WHERE apple_id = ?
			""", trackId);

		getTrack(null)
			.andExpect(jsonPath("$.data.rating.average").value(3.9))
			.andExpect(jsonPath("$.data.rating.count").value(4))
			.andExpect(jsonPath("$.data.rating.reviewCount").value(2))
			.andExpect(jsonPath("$.data.rating.histogram").value(contains(0, 0, 0, 0, 0, 1, 0, 2, 1, 0)));
	}

	@Test
	void 로그인하면_내_별점이_함께_온다() throws Exception {
		String email = uniqueEmail();
		String token = data(signup(email, "IOS")).path("accessToken").asString();
		Long userId = jdbcTemplate.queryForObject(
			"SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, email);

		getTrack(token).andExpect(jsonPath("$.data.myRating").value(nullValue()));   // 저장, 아직 평가 없음

		jdbcTemplate.update("""
			INSERT INTO track_ratings (user_id, track_id, score, review, is_public)
			SELECT ?, id, 9, '해 질 녘에 딱', true FROM tracks WHERE apple_id = ?
			""", userId, trackId);

		getTrack(token)
			.andExpect(jsonPath("$.data.myRating.score").value(9))
			.andExpect(jsonPath("$.data.myRating.review").value("해 질 녘에 딱"))
			.andExpect(jsonPath("$.data.myRating.isPublic").value(true))
			.andExpect(jsonPath("$.data.myRating.id").isNumber());
		// 비로그인 조회에는 다른 사람의 평가가 내 별점으로 붙지 않는다
		getTrack(null).andExpect(jsonPath("$.data.myRating").value(nullValue()));
	}

	@Test
	void 로그인하면_이_곡에_내가_단_태그가_오고_그대로_다시_저장할_수_있다() throws Exception {
		TestUser me = newUser(), other = newUser();
		getTrack(me.token()).andExpect(jsonPath("$.data.myTags", hasSize(0)));   // 저장, 아직 태그 없음
		String hidden = "숨길" + trackId;
		for (TestUser user : List.of(me, other)) {
			mockMvc.perform(put("/api/tracks/{id}/rating", trackId).header(HttpHeaders.AUTHORIZATION, user.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"score\":8}")).andExpect(status().isOk());
		}
		saveTags(me, "\"드라이브\",\"새벽감성\",\"" + hidden + "\"");
		saveTags(other, "\"운동\"");
		jdbcTemplate.update("UPDATE tags SET status = 'HIDDEN' WHERE name = ?", hidden);

		getTrack(me.token())
			.andExpect(jsonPath("$.data.myTags[*].name").value(containsInAnyOrder("드라이브", "새벽감성")))
			.andExpect(jsonPath("$.data.myTags[0].id").isNumber());
		saveTags(me, "\"드라이브\",\"새벽감성\"");
		getTrack(null).andExpect(jsonPath("$.data.myTags", hasSize(0)));
	}

	@Test
	void 많이_붙은_태그는_단_사람이_많은_순으로_최대_5개_온다() throws Exception {
		TestUser a = newUser(), b = newUser(), secret = newUser(), blinded = newUser();
		getTrack(null).andExpect(jsonPath("$.data.topTags", hasSize(0)));   // 저장, 아직 태그 없음
		for (TestUser user : List.of(a, b, secret, blinded)) {
			mockMvc.perform(put("/api/tracks/{id}/rating", trackId).header(HttpHeaders.AUTHORIZATION, user.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"score\":8}")).andExpect(status().isOk());
		}
		String many = "많이" + trackId, merged = "묶임" + trackId, hidden = "숨길" + trackId;
		saveTags(a, "\"%s\",\"가%s\",\"나%s\",\"다%s\",\"%s\"".formatted(many, trackId, trackId, trackId, hidden));
		saveTags(b, "\"%s\",\"%s\",\"라%s\",\"마%s\",\"%s\"".formatted(many, merged, trackId, trackId, hidden));
		saveTags(secret, "\"비밀" + trackId + "\"");
		saveTags(blinded, "\"가려짐" + trackId + "\"");
		jdbcTemplate.update("UPDATE tags SET status = 'HIDDEN' WHERE name = ?", hidden);
		jdbcTemplate.update("UPDATE tags SET canonical_tag_id = (SELECT id FROM tags WHERE name = ?) WHERE name = ?",
			many, merged);   // b는 대표·묶인 태그를 둘 다 달았지만 한 사람으로 센다
		jdbcTemplate.update("UPDATE track_ratings SET is_public = false WHERE user_id = ?", secret.id());
		jdbcTemplate.update("UPDATE track_ratings SET review_status = 'BLINDED' WHERE user_id = ?", blinded.id());

		getTrack(null)
			.andExpect(jsonPath("$.data.topTags", hasSize(5)))
			.andExpect(jsonPath("$.data.topTags[0].id").isNumber())
			.andExpect(jsonPath("$.data.topTags[0].name").value(many))
			.andExpect(jsonPath("$.data.topTags[0].count").value(2))
			.andExpect(jsonPath("$.data.topTags[1:].name").value(containsInAnyOrder(
				"가" + trackId, "나" + trackId, "다" + trackId, "라" + trackId)));
	}

	private void saveTags(TestUser user, String names) throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/tags", trackId).header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"tags\":[" + names + "]}")).andExpect(status().isOk());
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions getTrack(String token) throws Exception {
		var request = get("/api/tracks/{appleId}", trackId);
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
		return mockMvc.perform(request);
	}

	private CatalogTrack catalogTrack(long seed) {
		CatalogAlbum album = new CatalogAlbum("AL" + seed, "바깥", ARTIST, LocalDate.of(2025, 4, 11),
			null, null, null, 10, false, List.of("K-Pop"), null, null, null);
		return new CatalogTrack(trackId, null, TITLE, ARTIST, "바깥", 245_000L, LocalDate.of(2025, 4, 11),
			ARTIST, null, 1, 1, List.of("K-Pop"), APPLE_URL, "https://audio-ssl.itunes.apple.com/preview.m4a",
			null, null, true, album, List.of(new CatalogArtist("AR" + seed, ARTIST, null, null)));
	}
}
