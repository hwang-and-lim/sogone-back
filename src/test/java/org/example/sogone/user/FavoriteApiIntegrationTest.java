package org.example.sogone.user;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** 인생곡·즐겨찾는 장르·남의 평가 목록 (API 문서 4-2, 4-3, 8-2, 8-3) */
class FavoriteApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	private TestUser me;
	private String key;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
		key = UUID.randomUUID().toString().substring(0, 8);
		given(appleMusicClient.getTrack(anyString())).willAnswer(inv -> Optional.of(track(inv.getArgument(0))));
	}

	@Test
	void 인생곡은_통째로_바꾸고_새_곡은_PROFILE_원래_곡은_source를_유지한다() throws Exception {
		Long kept = jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class,
			saveTrackViaPut(List.of(t(1))));
		jdbcTemplate.update("UPDATE user_favorite_tracks SET source = 'ONBOARDING_SUGGEST' WHERE track_id = ?", kept);

		put(me, "/api/me/favorite-tracks", "{\"appleIds\":[\"%s\",\"%s\"]}".formatted(t(2), t(1)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].position").value(contains(1, 2)))
			.andExpect(jsonPath("$.data[*].track.appleId").value(contains(t(2), t(1))));

		assertThat(jdbcTemplate.queryForList("""
			SELECT f.source FROM user_favorite_tracks f JOIN tracks t ON t.id = f.track_id WHERE f.user_id = ? ORDER BY f.position
			""", String.class, me.id())).containsExactly("PROFILE", "ONBOARDING_SUGGEST");
		mockMvc.perform(get("/api/users/{id}/favorite-tracks", me.id()))
			.andExpect(jsonPath("$.data[0].track.title").value("곡 " + t(2)));
	}

	@Test
	void 인생곡은_0곡도_되고_10곡을_넘으면_400() throws Exception {
		put(me, "/api/me/favorite-tracks", "{\"appleIds\":[]}").andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
		String eleven = IntStream.range(0, 11).mapToObj(i -> "\"" + t(i) + "\"").reduce((a, b) -> a + "," + b).orElseThrow();
		put(me, "/api/me/favorite-tracks", "{\"appleIds\":[" + eleven + "]}").andExpect(status().isBadRequest());
	}

	@Test
	void 즐겨찾는_장르는_보낸_순서대로_저장하고_없는_장르면_400() throws Exception {
		List<Long> ids = jdbcTemplate.queryForList("SELECT id FROM genres WHERE slug IN ('jazz', 'pop') ORDER BY slug", Long.class);
		put(me, "/api/me/favorite-genres", "{\"genreIds\":[%d,%d]}".formatted(ids.get(1), ids.get(0)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].id").value(contains(ids.get(1).intValue(), ids.get(0).intValue())));
		mockMvc.perform(get("/api/me/favorite-genres").header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(jsonPath("$.data[0].slug").value("pop"));

		put(me, "/api/me/favorite-genres", "{\"genreIds\":[]}").andExpect(status().isBadRequest());
		put(me, "/api/me/favorite-genres", "{\"genreIds\":[999999999]}").andExpect(status().isBadRequest());
	}

	@Test
	void 남의_평가_목록은_나만_보기_리뷰의_글만_숨기고_리뷰만_필터를_준다() throws Exception {
		TestUser other = newUser();
		Long t1 = jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class, saveTrackViaPut(List.of(t(1))));
		Long t2 = jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class, saveTrackViaPut(List.of(t(2))));
		Long t3 = jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class, saveTrackViaPut(List.of(t(3))));
		jdbcTemplate.update("INSERT INTO track_ratings (user_id, track_id, score, review, is_public) VALUES (?, ?, 9, '공개 리뷰', true)", other.id(), t1);
		jdbcTemplate.update("INSERT INTO track_ratings (user_id, track_id, score, review, is_public) VALUES (?, ?, 7, '비밀 리뷰', false)", other.id(), t2);
		jdbcTemplate.update("INSERT INTO track_ratings (user_id, track_id, score) VALUES (?, ?, 5)", other.id(), t3);

		mockMvc.perform(get("/api/users/{id}/ratings", other.id()).param("sort", "SCORE_DESC"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.totalElements").value(3))
			.andExpect(jsonPath("$.data.content[*].review").value(contains("공개 리뷰", null, null)))
			.andExpect(jsonPath("$.data.content[1].score").value(7));   // 별점은 보인다
		mockMvc.perform(get("/api/users/{id}/ratings", other.id()).param("reviewOnly", "true"))
			.andExpect(jsonPath("$.data.totalElements").value(1))
			.andExpect(jsonPath("$.data.content[0].review").value("공개 리뷰"));
		// 본인이 보면 나만 보기 리뷰도 보인다
		mockMvc.perform(get("/api/users/{id}/ratings", other.id()).param("reviewOnly", "true")
				.header(HttpHeaders.AUTHORIZATION, other.bearer()))
			.andExpect(jsonPath("$.data.totalElements").value(2));
	}

	@Test
	void 나를_차단한_사용자의_인생곡과_평가는_404() throws Exception {
		TestUser other = newUser();
		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", other.id(), me.id());

		mockMvc.perform(get("/api/users/{id}/favorite-tracks", other.id()).header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/users/{id}/ratings", other.id()).header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isNotFound());
	}

	/** 인생곡 API로 곡을 DB에 저장시키고 Apple ID를 돌려준다 */
	private String saveTrackViaPut(List<String> appleIds) throws Exception {
		put(me, "/api/me/favorite-tracks", "{\"appleIds\":[\"%s\"]}".formatted(appleIds.getFirst())).andExpect(status().isOk());
		return appleIds.getFirst();
	}

	private String t(int i) {
		return "FT" + i + "-" + key;
	}

	private ResultActions put(TestUser who, String url, String body) throws Exception {
		return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url)
			.header(HttpHeaders.AUTHORIZATION, who.bearer()).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private CatalogTrack track(String id) {
		CatalogAlbum album = new CatalogAlbum("AL-" + id, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null, null, 1,
			true, List.of(), null, null, null);
		return new CatalogTrack(id, null, "곡 " + id, "가수", "앨범", 1L, LocalDate.of(2025, 1, 1), null, null, 1, 1,
			List.of(), null, null, null, null, true, album, List.of(new CatalogArtist("AR-" + key, "가수", null, null)));
	}
}
