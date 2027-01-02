package org.example.sogone.search;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.AppleMusicRateLimitException;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogSearchResult;
import org.example.sogone.external.appleMusic.CatalogSearchType;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 검색 API (GET /api/search) 통합 테스트.
 * - DB 먼저 + Apple 결과 합치기 + 같은 Apple ID 중복 제거, DB 곡만 별점
 * - 사용자 검색 (탈퇴·차단 제외), Apple 장애 시 partial, 종류별 페이지
 * 테스트마다 고유한 검색어(key)를 제목·이름에 넣어 다른 테스트 데이터와 섞이지 않게 한다.
 */
class SearchApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String key;

	@BeforeEach
	void setUp() {
		key = "k" + UUID.randomUUID().toString().substring(0, 8);
		given(appleMusicClient.search(anyString())).willReturn(CatalogSearchResult.empty());
		given(appleMusicClient.searchByType(anyString(), any(), anyInt(), any())).willReturn(CatalogSearchResult.empty());
	}

	/* ========================= 입력 ========================= */

	@Test
	void 검색어가_없거나_2자_미만이면_400() throws Exception {
		mockMvc.perform(get("/api/search")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("INVALID_INPUT"));
		mockMvc.perform(get("/api/search").param("q", " a ")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/search").param("q", "가")).andExpect(status().isBadRequest());
	}

	/* ========================= 통합 검색 ========================= */

	@Test
	void 통합_검색은_DB_결과를_먼저_두고_Apple_결과를_합쳐_중복을_지운다() throws Exception {
		String dbTrack = saveTrack("DB곡 " + key);
		jdbcTemplate.update("INSERT INTO track_stats (track_id, rating_count, rating_sum) SELECT id, 2, 16 FROM tracks WHERE apple_id = ?",
			dbTrack);
		String appleOnly = "AP" + key;
		// Apple 결과에 DB에 있는 곡(같은 Apple ID)이 다시 들어 있다
		given(appleMusicClient.search(key)).willReturn(new CatalogSearchResult(
			List.of(new CatalogArtist("AA" + key, "Apple 가수 " + key, null, null)),
			List.of(appleTrack(dbTrack, "DB곡 " + key), appleTrack(appleOnly, "Apple곡 " + key)),
			List.of(album("AL" + key, "Apple 앨범 " + key))));

		search(null, "q", key)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.tracks[*].appleId").value(contains(dbTrack, appleOnly)))
			.andExpect(jsonPath("$.data.tracks[0].rating.average").value(4.0))
			.andExpect(jsonPath("$.data.tracks[0].rating.count").value(2))
			.andExpect(jsonPath("$.data.tracks[1].rating").value(nullValue()))
			.andExpect(jsonPath("$.data.albums[*].appleId", hasItem("AL" + key)))
			.andExpect(jsonPath("$.data.artists[*].appleId", hasItem("AA" + key)))
			.andExpect(jsonPath("$.data.users").isArray())
			.andExpect(jsonPath("$.data.partial").value(false));
	}

	@Test
	void 통합_검색은_종류별로_최대_5개() throws Exception {
		given(appleMusicClient.search(key)).willReturn(new CatalogSearchResult(List.of(),
			IntStream.range(0, 8).mapToObj(i -> appleTrack("AP" + i + key, "곡" + i + key)).toList(), List.of()));

		search(null, "q", key).andExpect(jsonPath("$.data.tracks", hasSize(5)));
	}

	@Test
	void Apple을_부를_수_없으면_DB_결과만_주고_partial() throws Exception {
		String dbTrack = saveTrack("DB곡 " + key);
		given(appleMusicClient.search(key)).willThrow(new AppleMusicRateLimitException());

		search(null, "q", key)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.tracks", hasSize(1)))
			.andExpect(jsonPath("$.data.tracks[0].appleId").value(dbTrack))
			.andExpect(jsonPath("$.data.partial").value(true));
	}

	@Test
	void 검색어는_앞뒤_공백을_지우고_대소문자를_가리지_않는다() throws Exception {
		String dbTrack = saveTrack("MixedCase " + key);

		search(null, "q", "  " + ("mixedcase " + key).toUpperCase() + "  ")
			.andExpect(jsonPath("$.data.tracks", hasSize(1)))
			.andExpect(jsonPath("$.data.tracks[0].appleId").value(dbTrack));
	}

	@Test
	void 검색어의_퍼센트와_밑줄은_글자_그대로_찾는다() throws Exception {
		String withPercent = saveTrack(key + " 100%");
		saveTrack(key + " 1000");

		search(null, "q", key + " 100%")
			.andExpect(jsonPath("$.data.tracks", hasSize(1)))
			.andExpect(jsonPath("$.data.tracks[0].appleId").value(withPercent));
	}

	/* ========================= 사용자 ========================= */

	@Test
	void 사용자_검색은_탈퇴한_사용자와_차단_관계인_사용자를_뺀다() throws Exception {
		Long active = signupUser("활동" + key);
		Long deleted = signupUser("탈퇴" + key);
		Long blockedByMe = signupUser("내가차단" + key);
		Long blockedMe = signupUser("나를차단" + key);
		String myEmail = uniqueEmail();
		String myToken = data(signup(myEmail, "IOS")).path("accessToken").asString();
		Long me = jdbcTemplate.queryForObject("SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, myEmail);

		jdbcTemplate.update("UPDATE users SET status = 'DELETED', deleted_at = now() WHERE id = ?", deleted);
		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", me, blockedByMe);
		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", blockedMe, me);

		search(myToken, "q", key, "type", "USER")
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].userId").value(active.intValue()))
			.andExpect(jsonPath("$.data.partial").value(false));
		// 비로그인은 차단 관계가 없으므로 탈퇴한 사용자만 빠진다
		search(null, "q", key, "type", "USER")
			.andExpect(jsonPath("$.data.totalElements").value(3));
	}

	@Test
	void 반주_버전은_숨기고_검색어에_inst가_있으면_보여_준다() throws Exception {
		String song = saveTrack("노래 " + key);
		String inst = saveTrack("노래 " + key + " (Inst.)");
		CatalogTrack appleSong = appleTrack("AS" + key, "다른 노래 " + key);
		CatalogTrack appleMr = appleTrack("AM" + key, "다른 노래 " + key + " (Melody MR)");
		CatalogSearchResult apple = new CatalogSearchResult(List.of(), List.of(appleSong, appleMr), List.of());
		given(appleMusicClient.search(key)).willReturn(apple);
		given(appleMusicClient.searchByType(key, CatalogSearchType.SONGS, 25, 0)).willReturn(apple);
		String withInst = key + " (inst";
		given(appleMusicClient.searchByType(withInst, CatalogSearchType.SONGS, 25, 0)).willReturn(apple);

		search(null, "q", key).andExpect(jsonPath("$.data.tracks[*].appleId").value(contains(song, "AS" + key)));
		search(null, "q", key, "type", "TRACK")
			.andExpect(jsonPath("$.data.content[*].appleId").value(contains(song, "AS" + key)))
			.andExpect(jsonPath("$.data.totalElements").value(2));
		search(null, "q", withInst, "type", "TRACK")
			.andExpect(jsonPath("$.data.content[*].appleId").value(contains(inst, "AS" + key, "AM" + key)));
	}

	/* ========================= 종류별 검색 ========================= */

	@Test
	void 곡_검색은_DB와_Apple_두_페이지를_합쳐_페이지로_나눈다() throws Exception {
		String dbTrack = saveTrack("DB곡 " + key);
		// Apple 1페이지 25곡 (DB 곡과 같은 ID 1개 포함), 2페이지 3곡 → 합쳐서 1 + 24 + 3 = 28곡
		List<CatalogTrack> page1 = new java.util.ArrayList<>(
			IntStream.range(0, 24).mapToObj(i -> appleTrack("P1-" + i + key, "곡" + key)).toList());
		page1.add(appleTrack(dbTrack, "DB곡 " + key));
		given(appleMusicClient.searchByType(key, CatalogSearchType.SONGS, 25, 0))
			.willReturn(new CatalogSearchResult(List.of(), page1, List.of()));
		given(appleMusicClient.searchByType(key, CatalogSearchType.SONGS, 25, 25))
			.willReturn(new CatalogSearchResult(List.of(),
				IntStream.range(0, 3).mapToObj(i -> appleTrack("P2-" + i + key, "곡" + key)).toList(), List.of()));

		search(null, "q", key, "type", "TRACK", "page", "0", "size", "20")
			.andExpect(jsonPath("$.data.content", hasSize(20)))
			.andExpect(jsonPath("$.data.content[0].appleId").value(dbTrack))
			.andExpect(jsonPath("$.data.content[0].rating.count").value(0))   // DB 곡: 평가 없음
			.andExpect(jsonPath("$.data.content[1].rating").value(nullValue()))  // Apple 곡
			.andExpect(jsonPath("$.data.totalElements").value(28))
			.andExpect(jsonPath("$.data.hasNext").value(true))
			.andExpect(jsonPath("$.data.partial").value(false));
		search(null, "q", key, "type", "TRACK", "page", "1", "size", "20")
			.andExpect(jsonPath("$.data.content", hasSize(8)))
			.andExpect(jsonPath("$.data.hasNext").value(false));
	}

	@Test
	void 앨범_아티스트_종류별_검색() throws Exception {
		given(appleMusicClient.searchByType(key, CatalogSearchType.ALBUMS, 25, 0))
			.willReturn(new CatalogSearchResult(List.of(), List.of(), List.of(album("AL" + key, "앨범 " + key))));
		given(appleMusicClient.searchByType(key, CatalogSearchType.ARTISTS, 25, 0))
			.willReturn(new CatalogSearchResult(List.of(new CatalogArtist("AA" + key, "가수 " + key, null, null)),
				List.of(), List.of()));

		search(null, "q", key, "type", "ALBUM")
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].appleId").value("AL" + key))
			.andExpect(jsonPath("$.data.content[0].artistName").value("가수"));
		search(null, "q", key, "type", "ARTIST")
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].appleId").value("AA" + key));
	}

	@Test
	void 종류별_검색도_Apple_장애면_partial() throws Exception {
		String dbTrack = saveTrack("DB곡 " + key);
		given(appleMusicClient.searchByType(eq(key), eq(CatalogSearchType.SONGS), anyInt(), any()))
			.willThrow(new AppleMusicRateLimitException());

		search(null, "q", key, "type", "TRACK")
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].appleId").value(dbTrack))
			.andExpect(jsonPath("$.data.partial").value(true));
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions search(String token, String... params) throws Exception {
		var request = get("/api/search");
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
		return mockMvc.perform(request);
	}

	private String saveTrack(String title) {
		String id = "DB" + Math.abs(title.hashCode()) + key;
		catalogUpsertService.trackUpsert(new CatalogTrack(id, null, title, "가수", "앨범", 180_000L,
			LocalDate.of(2025, 1, 1), null, null, 1, 1, List.of(), null, null, null, null, true,
			album("ALB" + id, "앨범"), List.of(new CatalogArtist("AR" + id, "가수", null, null))));
		return id;
	}

	private CatalogTrack appleTrack(String id, String title) {
		return new CatalogTrack(id, null, title, "가수", "앨범", 180_000L, LocalDate.of(2025, 1, 1), null, null,
			1, 1, List.of(), null, null, null, null, true, null, List.of());
	}

	private CatalogAlbum album(String id, String title) {
		return new CatalogAlbum(id, title, "가수", LocalDate.of(2025, 1, 1), null, null, null, 1, true, List.of(),
			null, null, null);
	}

	private Long signupUser(String nickname) throws Exception {
		String email = uniqueEmail();
		markEmailVerified(email);
		postJson("/api/auth/signup", """
			{"email":"%s","password":"%s","nickname":"%s","platform":"IOS"}
			""".formatted(email, PASSWORD, nickname));
		return jdbcTemplate.queryForObject("SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, email);
	}
}
