package org.example.sogone.wishlist;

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

/** 들어볼래요 (8-1)·듣기 기록 (15장) */
class WishlistApiIntegrationTest extends IntegrationTestSupport {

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
	void 담으면_DB에_없는_곡도_저장하고_담긴_수가_한_번만_늘어난다() throws Exception {
		add(t(1), "{\"source\":\"RECOMMENDATION\"}").andExpect(status().isNoContent());
		add(t(1), "{\"source\":\"RECOMMENDATION\"}").andExpect(status().isNoContent());

		assertThat(wishlistCount(t(1))).isEqualTo(1);
		send(get("/api/me/wishlist"))
			.andExpect(jsonPath("$.data.content[0].track.appleId").value(t(1)))
			.andExpect(jsonPath("$.data.content[0].source").value("RECOMMENDATION"))
			.andExpect(jsonPath("$.data.content[0].myScore").value(nullValue()))
			.andExpect(jsonPath("$.data.content[0].addedAt").isNotEmpty());

		send(delete("/api/me/wishlist/{id}", t(1))).andExpect(status().isNoContent());
		send(delete("/api/me/wishlist/{id}", t(1))).andExpect(status().isNoContent());
		assertThat(wishlistCount(t(1))).isZero();
	}

	@Test
	void 평가_여부로_거르고_평가한_곡은_내_별점을_준다() throws Exception {
		add(t(1), null);
		add(t(2), null);
		mockMvc.perform(put("/api/tracks/{id}/rating", t(2)).header(HttpHeaders.AUTHORIZATION, me.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"score\":8}")).andExpect(status().isOk());

		send(get("/api/me/wishlist").param("filter", "UNRATED"))
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].track.appleId").value(t(1)));
		send(get("/api/me/wishlist").param("filter", "RATED"))
			.andExpect(jsonPath("$.data.content[0].track.appleId").value(t(2)))
			.andExpect(jsonPath("$.data.content[0].myScore").value(8));
	}

	@Test
	void 이미_평가한_곡을_담으면_평가한_곡으로_분류된다() throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/rating", t(3)).header(HttpHeaders.AUTHORIZATION, me.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"score\":6}")).andExpect(status().isOk());
		add(t(3), null);

		send(get("/api/me/wishlist").param("filter", "UNRATED")).andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 커뮤니티_글에서_담으면_글의_담긴_수가_오른다() throws Exception {
		Long postId = jdbcTemplate.queryForObject("""
			INSERT INTO posts (user_id, type, genre_id, title, body) SELECT ?, 'RECOMMEND', id, '제목', '본문'
			FROM genres WHERE slug = 'etc' RETURNING id
			""", Long.class, me.id());
		add(t(1), "{\"source\":\"COMMUNITY\",\"postId\":%d}".formatted(postId));
		add(t(1), "{\"source\":\"COMMUNITY\",\"postId\":%d}".formatted(postId));   // 이미 담김 → 다시 세지 않음

		assertThat(jdbcTemplate.queryForObject("SELECT wishlist_count FROM posts WHERE id = ?", Integer.class, postId))
			.isEqualTo(1);
	}

	@Test
	void 바로가기를_누르면_기록하고_평가_안_한_곡은_자동으로_담는다() throws Exception {
		add(t(1), null);
		send(delete("/api/me/wishlist/{id}", t(1)));   // DB에는 저장된 상태

		send(post("/api/events/listen").header("X-Platform", "ios").contentType(MediaType.APPLICATION_JSON)
				.content("{\"appleId\":\"%s\",\"eventType\":\"OUTBOUND_CLICK\",\"service\":\"MELON\",\"screen\":\"TRACK\"}".formatted(t(1))))
			.andExpect(status().isAccepted());

		assertThat(jdbcTemplate.queryForMap(
			"SELECT event_type, service, screen, platform, track_id IS NOT NULL AS has_track FROM listen_events WHERE user_id = ?",
			me.id())).containsEntry("service", "MELON").containsEntry("platform", "IOS").containsEntry("has_track", true);
		send(get("/api/me/wishlist")).andExpect(jsonPath("$.data.content[0].source").value("AUTO_OUTBOUND"));
	}

	@Test
	void DB에_없는_곡의_기록도_남기고_묶음은_50개까지() throws Exception {
		send(post("/api/events/listen/batch").contentType(MediaType.APPLICATION_JSON).content("""
				{"events":[{"appleId":"none-%s","eventType":"PREVIEW_PLAY"},
				           {"appleId":"none2-%s","eventType":"OUTBOUND_CLICK","service":"SPOTIFY"}]}
				""".formatted(key, key)))
			.andExpect(status().isAccepted());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM listen_events WHERE user_id = ? AND track_id IS NULL",
			Integer.class, me.id())).isEqualTo(2);
		send(get("/api/me/wishlist")).andExpect(jsonPath("$.data.totalElements").value(0));   // DB에 없는 곡은 자동 담기 안 함

		String many = "{\"events\":[" + String.join(",", java.util.Collections.nCopies(51,
			"{\"appleId\":\"x\",\"eventType\":\"PREVIEW_PLAY\"}")) + "]}";
		send(post("/api/events/listen/batch").contentType(MediaType.APPLICATION_JSON).content(many))
			.andExpect(status().isBadRequest());
		// 바로가기 클릭인데 service가 없으면 400
		send(post("/api/events/listen").contentType(MediaType.APPLICATION_JSON)
			.content("{\"appleId\":\"x\",\"eventType\":\"OUTBOUND_CLICK\"}")).andExpect(status().isBadRequest());
	}

	private ResultActions add(String appleId, String body) throws Exception {
		var request = put("/api/me/wishlist/{id}", appleId).header(HttpHeaders.AUTHORIZATION, me.bearer());
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mockMvc.perform(request);
	}

	private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
		throws Exception {
		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, me.bearer()));
	}

	private int wishlistCount(String appleId) {
		return jdbcTemplate.queryForObject(
			"SELECT s.wishlist_count FROM track_stats s JOIN tracks t ON t.id = s.track_id WHERE t.apple_id = ?",
			Integer.class, appleId);
	}

	private String t(int i) {
		return "W" + i + "-" + key;
	}

	private CatalogTrack track(String id) {
		CatalogAlbum album = new CatalogAlbum("AL-" + id, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null, null, 1,
			true, List.of(), null, null, null);
		return new CatalogTrack(id, null, "곡", "가수", "앨범", 1L, LocalDate.of(2025, 1, 1), null, null, 1, 1, List.of(),
			null, null, null, null, true, album, List.of(new CatalogArtist("AR-" + key, "가수", null, null)));
	}
}
