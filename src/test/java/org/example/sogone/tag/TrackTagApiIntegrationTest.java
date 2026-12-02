package org.example.sogone.tag;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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

/** 곡에 태그 달기 + 태그 통계 (API 문서 7-2) */
class TrackTagApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	private TestUser me;
	private String key;
	private String trackId;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
		key = UUID.randomUUID().toString().substring(0, 8);
		trackId = "TG-" + key;
		given(appleMusicClient.getTrack(anyString())).willAnswer(inv -> Optional.of(track(inv.getArgument(0))));
		rate(me, trackId);
	}

	@Test
	void 공식_태그_시드가_들어_있다() {
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM tags WHERE is_official AND category IS NOT NULL",
			Integer.class)).isGreaterThanOrEqualTo(24);
	}

	@Test
	void 이름을_정리해서_찾고_없으면_자유_태그로_만든다() throws Exception {
		String free = "Late Night " + key.substring(0, 4);
		tags(me, "[\"  #새벽감성 \", \"  %s  \"]".formatted(free.replace(" ", "   ")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].name").value(contains("새벽감성", free.toLowerCase())));

		Map<String, Object> created = jdbcTemplate.queryForMap("SELECT is_official, user_id FROM tags WHERE name = ?",
			free.toLowerCase());
		assertThat(created).containsEntry("is_official", false).containsEntry("user_id", me.id());
	}

	@Test
	void 보낸_목록으로_통째로_바꾸고_통계를_전체와_장르_행에_센다() throws Exception {
		// 다른 테스트와 통계가 섞이지 않게 이 테스트만 쓰는 태그 이름
		String a = "a" + key, b = "b" + key, c = "c" + key;
		tags(me, "[\"%s\", \"%s\"]".formatted(a, b)).andExpect(status().isOk());
		tags(me, "[\"%s\", \"%s\"]".formatted(b, c)).andExpect(status().isOk());

		assertThat(myTags()).containsExactlyInAnyOrder(b, c);
		assertThat(stats(a, true)).containsEntry("use_count", 0).containsEntry("user_count", 0);
		assertThat(stats(b, true)).containsEntry("use_count", 1).containsEntry("user_count", 1);
		assertThat(stats(b, false)).containsEntry("use_count", 1);   // 곡 대표 장르 행
	}

	@Test
	void 같은_사람이_여러_곡에_달아도_사용자_수는_한_명() throws Exception {
		String other = "TG2-" + key;
		rate(me, other);
		tags(me, "[\"드라이브\"]");
		mockMvc.perform(put("/api/tracks/{id}/tags", other).header(HttpHeaders.AUTHORIZATION, me.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"tags\":[\"드라이브\"]}")).andExpect(status().isOk());

		Map<String, Object> all = stats("드라이브", true);
		assertThat(((Number)all.get("use_count")).intValue()).isGreaterThanOrEqualTo(2);
		int usersBefore = ((Number)all.get("user_count")).intValue();
		// 한 곡에서만 빼면 아직 다른 곡에 남아 있어 사용자 수는 그대로
		tags(me, "[]");
		assertThat(((Number)stats("드라이브", true).get("user_count")).intValue()).isEqualTo(usersBefore);
	}

	@Test
	void 별점을_지우면_태그와_태그_통계도_되돌린다() throws Exception {
		tags(me, "[\"카페\"]");
		int before = ((Number)stats("카페", true).get("use_count")).intValue();

		mockMvc.perform(delete("/api/tracks/{id}/rating", trackId).header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isNoContent());

		assertThat(myTags()).isEmpty();
		assertThat(((Number)stats("카페", true).get("use_count")).intValue()).isEqualTo(before - 1);
	}

	@Test
	void 규칙에_맞지_않으면_400_별점이_없으면_404() throws Exception {
		tags(me, "[\"" + "가".repeat(16) + "\"]").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("INVALID_TAG"));
		tags(me, "[\"   \"]").andExpect(status().isBadRequest());
		tags(me, "[\"www.spam.com\"]").andExpect(status().isBadRequest()).andExpect(jsonPath("$.data.code").value("INVALID_TAG"));
		tags(me, "[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\"]").andExpect(status().isBadRequest());

		mockMvc.perform(put("/api/tracks/{id}/tags", "none-" + key).header(HttpHeaders.AUTHORIZATION, me.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"tags\":[\"카페\"]}"))
			.andExpect(status().isNotFound()).andExpect(jsonPath("$.data.code").value("RATING_NOT_FOUND"));
	}

	private void rate(TestUser who, String appleId) throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/rating", appleId).header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"score\":8}")).andExpect(status().isOk());
	}

	private ResultActions tags(TestUser who, String jsonArray) throws Exception {
		return mockMvc.perform(put("/api/tracks/{id}/tags", trackId).header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"tags\":" + jsonArray + "}"));
	}

	private List<String> myTags() {
		return jdbcTemplate.queryForList("""
			SELECT g.name FROM track_tags tt JOIN tags g ON g.id = tt.tag_id JOIN tracks t ON t.id = tt.track_id
			WHERE tt.user_id = ? AND t.apple_id = ?
			""", String.class, me.id(), trackId);
	}

	/** @param all true면 전체 장르 행, false면 곡 대표 장르(K-Pop) 행 */
	private Map<String, Object> stats(String tagName, boolean all) {
		return jdbcTemplate.queryForMap("""
			SELECT s.use_count, s.user_count FROM tag_stats s JOIN tags g ON g.id = s.tag_id
			WHERE g.name = ? AND s.genre_id IS NOT DISTINCT FROM (CASE WHEN ? THEN NULL ELSE (SELECT id FROM genres WHERE slug = 'k-pop') END)
			""", tagName, all);
	}

	private CatalogTrack track(String id) {
		CatalogAlbum album = new CatalogAlbum("AL-" + id, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null, null, 1,
			true, List.of("K-Pop"), null, null, null);
		return new CatalogTrack(id, null, "곡", "가수", "앨범", 1L, LocalDate.of(2025, 1, 1), null, null, 1, 1,
			List.of("K-Pop"), null, null, null, null, true, album, List.of(new CatalogArtist("AR-" + key, "가수", null, null)));
	}
}
