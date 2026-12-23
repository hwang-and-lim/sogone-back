package org.example.sogone.onboarding;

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
import org.example.sogone.external.appleMusic.AppleMusicRateLimitException;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.CatalogSearchResult;
import org.example.sogone.external.appleMusic.CatalogSearchType;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** 온보딩 (API 문서 3장) + 온보딩 아티스트 시드 */
class OnboardingApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	private TestUser me;
	private String key;
	private List<Long> genreIds;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
		key = UUID.randomUUID().toString().substring(0, 8);
		genreIds = IntStream.range(0, 3).mapToObj(i -> jdbcTemplate.queryForObject(
			"INSERT INTO genres (name, slug, sort_order) VALUES (?, ?, 1) RETURNING id", Long.class,
			"온보딩장르" + i + key, "onb-" + i + "-" + key)).toList();
		// Apple: 아티스트 상세(인기곡 포함)와 곡을 id로 만들어 돌려준다
		given(appleMusicClient.getArtist(anyString())).willAnswer(inv -> Optional.of(artistDetail(inv.getArgument(0))));
		given(appleMusicClient.getTrack(anyString())).willAnswer(inv -> Optional.of(track(inv.getArgument(0), "A-" + key)));
	}

	/* ========================= 아티스트·인기곡 ========================= */

	@Test
	void 고른_장르의_활성_온보딩_아티스트를_장르_순서대로_준다() throws Exception {
		Long a1 = artist("첫째"), a2 = artist("둘째"), hidden = artist("숨김");
		jdbcTemplate.update("INSERT INTO onboarding_artists (genre_id, artist_id, sort_order) VALUES (?, ?, 2), (?, ?, 1)",
			genreIds.get(0), a1, genreIds.get(0), a2);
		jdbcTemplate.update("INSERT INTO onboarding_artists (genre_id, artist_id, sort_order, is_active) VALUES (?, ?, 3, false)",
			genreIds.get(0), hidden);

		mockMvc.perform(get("/api/onboarding/artists").param("genreIds", genreIds.get(1) + "," + genreIds.get(0))
				.header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].genre.id").value(contains(genreIds.get(1).intValue(), genreIds.get(0).intValue())))
			.andExpect(jsonPath("$.data[0].artists").isEmpty())
			.andExpect(jsonPath("$.data[1].artists[*].name").value(contains("둘째" + key, "첫째" + key)));
	}

	@Test
	void 고른_아티스트의_인기곡을_번갈아_섞어_최대_30곡() throws Exception {
		mockMvc.perform(get("/api/onboarding/tracks").param("artistAppleIds", "X-" + key + ",Y-" + key)
				.header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.tracks", hasSize(30)))   // 아티스트당 20곡 → 30곡까지
			.andExpect(jsonPath("$.data.tracks[0].appleId").value("X-" + key + "-T0"))
			.andExpect(jsonPath("$.data.tracks[1].appleId").value("Y-" + key + "-T0"))
			.andExpect(jsonPath("$.data.partial").value(false));
	}

	@Test
	void 인기곡을_못_받은_아티스트가_있으면_partial() throws Exception {
		given(appleMusicClient.getArtist("down-" + key)).willThrow(new AppleMusicRateLimitException());

		mockMvc.perform(get("/api/onboarding/tracks").param("artistAppleIds", "X-" + key + ",down-" + key)
				.header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(jsonPath("$.data.tracks", hasSize(20)))
			.andExpect(jsonPath("$.data.partial").value(true));
	}

	/* ========================= 완료 ========================= */

	@Test
	void 완료하면_장르_팔로우_인생곡_닉네임_onboarded_at을_저장한다() throws Exception {
		String nickname = "온보딩_" + key.substring(0, 5);
		complete(me, nickname, genreIds, List.of("AR1-" + key), List.of("T1-" + key, "T2-" + key, "T3-" + key))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.onboarded").value(true));

		assertThat(jdbcTemplate.queryForList("SELECT genre_id FROM user_favorite_genres WHERE user_id = ? ORDER BY sort_order",
			Long.class, me.id())).containsExactlyElementsOf(genreIds);
		assertThat(jdbcTemplate.queryForObject("""
			SELECT f.source FROM artist_follows f JOIN artists a ON a.id = f.artist_id WHERE f.user_id = ? AND a.apple_id = ?
			""", String.class, me.id(), "AR1-" + key)).isEqualTo("ONBOARDING");
		assertThat(jdbcTemplate.queryForList("""
			SELECT t.apple_id FROM user_favorite_tracks f JOIN tracks t ON t.id = f.track_id WHERE f.user_id = ? ORDER BY f.position
			""", String.class, me.id())).containsExactly("T1-" + key, "T2-" + key, "T3-" + key);
		assertThat(jdbcTemplate.queryForMap("SELECT nickname, onboarded_at FROM users WHERE id = ?", me.id()))
			.containsEntry("nickname", nickname);
		mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(jsonPath("$.data.onboarded").value(true));
	}

	@Test
	void 두_번_완료하면_409_ALREADY_ONBOARDED() throws Exception {
		List<String> tracks = List.of("T1-" + key, "T2-" + key, "T3-" + key);
		complete(me, null, genreIds, List.of("AR1-" + key), tracks).andExpect(status().isOk());

		complete(me, null, genreIds, List.of("AR1-" + key), tracks)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("ALREADY_ONBOARDED"));
	}

	@Test
	void 장르_3개_미만_아티스트_0명_곡_3곡_미만이나_10곡_초과는_400() throws Exception {
		List<String> three = List.of("T1-" + key, "T2-" + key, "T3-" + key);
		complete(me, null, genreIds.subList(0, 2), List.of("AR1-" + key), three).andExpect(status().isBadRequest());
		complete(me, null, genreIds, List.of(), three).andExpect(status().isBadRequest());
		complete(me, null, genreIds, List.of("AR1-" + key), three.subList(0, 2)).andExpect(status().isBadRequest());
		complete(me, null, genreIds, List.of("AR1-" + key),
			IntStream.range(0, 11).mapToObj(i -> "T" + i + "-" + key).toList()).andExpect(status().isBadRequest());
		// 같은 곡을 세 번 보내도 실제로는 1곡
		complete(me, null, genreIds, List.of("AR1-" + key), List.of("T1-" + key, "T1-" + key, "T1-" + key))
			.andExpect(status().isBadRequest());
		assertThat(jdbcTemplate.queryForObject("SELECT onboarded_at FROM users WHERE id = ?", Object.class, me.id())).isNull();
	}

	/* ========================= 시드 ========================= */

	@Test
	void 시드는_장르별로_Apple에서_찾은_아티스트_12명을_등록하고_다시_실행하면_건너뛴다() throws Exception {
		given(appleMusicClient.searchByType(anyString(), eq(CatalogSearchType.ARTISTS), eq(1), eq(0)))
			.willAnswer(inv -> new CatalogSearchResult(
				List.of(new CatalogArtist("SEED-" + Math.abs(inv.getArgument(0).hashCode()), inv.getArgument(0), null, null)),
				List.of(), List.of()));
		String adminToken = newAdmin().token();

		mockMvc.perform(post("/api/admin/onboarding-artists/seed").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.k-pop").value(12))
			.andExpect(jsonPath("$.data.jazz").value(12));
		assertThat(jdbcTemplate.queryForObject("""
			SELECT count(*) FROM onboarding_artists o JOIN genres g ON g.id = o.genre_id WHERE g.slug = 'k-pop'
			""", Integer.class)).isEqualTo(12);

		mockMvc.perform(post("/api/admin/onboarding-artists/seed").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(jsonPath("$.data.k-pop").value(0));
		// 일반 사용자는 실행할 수 없다
		mockMvc.perform(post("/api/admin/onboarding-artists/seed").header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isForbidden());
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions complete(TestUser who, String nickname, List<Long> genres, List<String> artists,
		List<String> tracks) throws Exception {
		var body = new java.util.LinkedHashMap<String, Object>();
		if (nickname != null) {
			body.put("nickname", nickname);
		}
		body.put("genreIds", genres);
		body.put("artistAppleIds", artists);
		body.put("favoriteTracks", tracks.stream().map(id -> java.util.Map.of("appleId", id, "source", "ONBOARDING_SUGGEST")).toList());
		return mockMvc.perform(post("/api/onboarding/complete").header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
	}

	private Long artist(String name) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO artists (primary_genre_id, apple_id, name, synced_at)
			SELECT id, ?, ?, now() FROM genres WHERE slug = 'etc' RETURNING id
			""", Long.class, "OA-" + name + key, name + key);
	}

	private CatalogArtistDetail artistDetail(String appleId) {
		List<CatalogTrack> top = IntStream.range(0, 20).mapToObj(i -> track(appleId + "-T" + i, appleId)).toList();
		return new CatalogArtistDetail(new CatalogArtist(appleId, "가수 " + appleId, null, null), List.of(), List.of(), top,
			List.of(), null);
	}

	private CatalogTrack track(String id, String artistId) {
		CatalogAlbum album = new CatalogAlbum("AL-" + id, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null, null, 1,
			true, List.of(), null, null, null);
		return new CatalogTrack(id, null, "곡 " + id, "가수", "앨범", 1L, LocalDate.of(2025, 1, 1), null, null, 1, 1,
			List.of(), null, null, null, null, true, album, List.of(new CatalogArtist(artistId, "가수", null, null)));
	}
}
