package org.example.sogone.community;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.example.sogone.community.service.HotScoreUpdater;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 글 목록 (GET /api/posts)·글 좋아요 (PUT/DELETE /api/posts/{id}/like)·hot_score 배치 통합 테스트.
 * 다른 테스트의 글과 섞이지 않게 테스트마다 새 장르를 만들고 그 장르로 거른다
 */
class PostListApiIntegrationTest extends IntegrationTestSupport {

	@Autowired
	CatalogUpsertService catalogUpsertService;

	@Autowired
	HotScoreUpdater hotScoreUpdater;

	private String key;
	private String slug;
	private Long genreId;
	private Long childGenreId;
	private TestUser author;

	@BeforeEach
	void setUp() throws Exception {
		key = UUID.randomUUID().toString().substring(0, 8);
		slug = "g-" + key;
		genreId = insertGenre("장르 " + key, slug, null);
		childGenreId = insertGenre("하위 " + key, "c-" + key, genreId);
		author = newUser();
	}

	/* ========================= 필터 ========================= */

	@Test
	void 장르는_하위_장르_글도_포함하고_유형으로_거를_수_있다() throws Exception {
		Long talk = write("TALK", genreId, null);
		Long request = write("REQUEST", childGenreId, null);

		list(get("/api/posts").param("genre", slug).param("sort", "LATEST"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.totalElements").value(2))
			.andExpect(jsonPath("$.data.content[*].postId").value(contains(request.intValue(), talk.intValue())))
			.andExpect(jsonPath("$.data.content[0].bodyPreview").value("본문"))
			.andExpect(jsonPath("$.data.content[0].bestComment").value(nullValue()));
		list(get("/api/posts").param("genre", slug).param("sort", "LATEST").param("type", "TALK"))
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].postId").value(talk));
		list(get("/api/posts").param("genre", "none-" + key)).andExpect(status().isNotFound());
	}

	@Test
	void 삭제_블라인드_차단_관계_글은_빠진다() throws Exception {
		Long visible = write("TALK", genreId, null);
		Long deleted = write("TALK", genreId, null);
		Long blinded = write("TALK", genreId, null);
		jdbcTemplate.update("UPDATE posts SET deleted_at = now() WHERE id = ?", deleted);
		jdbcTemplate.update("UPDATE posts SET status = 'BLINDED' WHERE id = ?", blinded);

		list(get("/api/posts").param("genre", slug).param("sort", "LATEST"))
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].postId").value(visible));

		TestUser blocker = newUser();
		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", blocker.id(), author.id());
		list(get("/api/posts").param("genre", slug).param("sort", "LATEST").header(HttpHeaders.AUTHORIZATION, blocker.bearer()))
			.andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 태그는_묶인_태그로_달아도_대표_태그로_찾는다() throws Exception {
		Long canonical = jdbcTemplate.queryForObject(
			"INSERT INTO tags (name, is_official) VALUES (?, true) RETURNING id", Long.class, "대표" + key);
		jdbcTemplate.update("INSERT INTO tags (name, canonical_tag_id) VALUES (?, ?)", "별칭" + key, canonical);
		Long tagged = write("TALK", genreId, "\"tags\":[\"별칭" + key + "\"]");
		write("TALK", genreId, null);

		list(get("/api/posts").param("genre", slug).param("sort", "LATEST").param("tag", "대표" + key))
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].postId").value(tagged));
		list(get("/api/posts").param("genre", slug).param("tag", "없는태그" + key))
			.andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 연대는_첨부_곡_발매일로_거른다() throws Exception {
		String old = saveTrack("T90" + key, LocalDate.of(1995, 5, 1));
		String recent = saveTrack("T20" + key, LocalDate.of(2021, 5, 1));
		Long nineties = write("TALK", genreId, "\"attachments\":[{\"trackAppleId\":\"" + old + "\"}]");
		write("TALK", genreId, "\"attachments\":[{\"trackAppleId\":\"" + recent + "\"}]");

		list(get("/api/posts").param("genre", slug).param("sort", "LATEST").param("decade", "1990"))
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].postId").value(nineties))
			.andExpect(jsonPath("$.data.content[0].attachments[0].track.appleId").value(old));
		list(get("/api/posts").param("decade", "1995")).andExpect(status().isBadRequest());
	}

	@Test
	void 즐겨찾는_장르와_취향_정렬은_로그인이_필요하다() throws Exception {
		list(get("/api/posts").param("genre", "favorites")).andExpect(status().isUnauthorized());
		list(get("/api/posts").param("sort", "TASTE")).andExpect(status().isUnauthorized());

		Long otherGenre = insertGenre("다른 " + key, "o-" + key, null);
		Long favorite = write("TALK", genreId, null);
		Long other = write("TALK", otherGenre, null);   // 더 최신
		TestUser viewer = newUser();
		jdbcTemplate.update("INSERT INTO user_favorite_genres (user_id, genre_id, sort_order) VALUES (?, ?, 0)",
			viewer.id(), genreId);

		list(get("/api/posts").param("genre", "favorites").header(HttpHeaders.AUTHORIZATION, viewer.bearer()))
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].postId").value(favorite));
		// 즐겨찾는 장르 글이 먼저, 나머지는 최신순 (다른 테스트 글이 섞여도 두 글의 앞뒤만 본다)
		String body = list(get("/api/posts").param("sort", "TASTE").param("size", "50")
			.header(HttpHeaders.AUTHORIZATION, viewer.bearer()))
			.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		assertThat(body.indexOf("\"postId\":" + favorite + ",")).isGreaterThanOrEqualTo(0)
			.isLessThan(body.indexOf("\"postId\":" + other + ","));
	}

	/* ========================= 정렬 ========================= */

	@Test
	void HOT은_점수순이고_기간_밖의_글은_빠진다() throws Exception {
		Long quiet = write("TALK", genreId, null);
		Long popular = write("TALK", genreId, null);
		Long old = write("TALK", genreId, null);
		jdbcTemplate.update("UPDATE posts SET like_count = 10, comment_count = 5 WHERE id = ?", popular);
		jdbcTemplate.update("UPDATE posts SET like_count = 100, created_at = now() - interval '10 days' WHERE id = ?", old);
		hotScoreUpdater.refresh();

		list(get("/api/posts").param("genre", slug))   // 기본 HOT·WEEK
			.andExpect(jsonPath("$.data.content[*].postId").value(contains(popular.intValue(), quiet.intValue())));
		list(get("/api/posts").param("genre", slug).param("period", "MONTH"))
			.andExpect(jsonPath("$.data.content", hasSize(3)));
		list(get("/api/posts").param("genre", slug).param("sort", "WRONG")).andExpect(status().isBadRequest());
	}

	@Test
	void 페이지가_겹치거나_빠지지_않는다() throws Exception {
		for (int i = 0; i < 5; i++) {
			write("TALK", genreId, null);
		}
		List<Integer> all = new java.util.ArrayList<>();
		for (int page = 0; page < 3; page++) {
			String body = list(get("/api/posts").param("genre", slug).param("sort", "LATEST")
				.param("page", String.valueOf(page)).param("size", "2"))
				.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
			all.addAll(com.jayway.jsonpath.JsonPath.read(body, "$.data.content[*].postId"));
		}
		assertThat(all).hasSize(5).doesNotHaveDuplicates();
	}

	/* ========================= 좋아요 ========================= */

	@Test
	void 좋아요는_중복_호출해도_한_번만_세고_목록에_likedByMe로_보인다() throws Exception {
		Long postId = write("TALK", genreId, null);
		TestUser fan = newUser();

		like(put("/api/posts/{id}/like", postId), fan)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.likeCount").value(1))
			.andExpect(jsonPath("$.data.liked").value(true));
		like(put("/api/posts/{id}/like", postId), fan).andExpect(jsonPath("$.data.likeCount").value(1));
		like(put("/api/posts/{id}/like", postId), author).andExpect(jsonPath("$.data.likeCount").value(2));

		list(get("/api/posts").param("genre", slug).param("sort", "LATEST").header(HttpHeaders.AUTHORIZATION, fan.bearer()))
			.andExpect(jsonPath("$.data.content[0].likedByMe").value(true))
			.andExpect(jsonPath("$.data.content[0].likeCount").value(2));

		like(delete("/api/posts/{id}/like", postId), fan)
			.andExpect(jsonPath("$.data.likeCount").value(1))
			.andExpect(jsonPath("$.data.liked").value(false));
		like(delete("/api/posts/{id}/like", postId), fan).andExpect(jsonPath("$.data.likeCount").value(1));
	}

	@Test
	void 삭제_블라인드된_글은_좋아요_404_비로그인은_401() throws Exception {
		Long postId = write("TALK", genreId, null);
		mockMvc.perform(put("/api/posts/{id}/like", postId)).andExpect(status().isUnauthorized());

		jdbcTemplate.update("UPDATE posts SET status = 'BLINDED' WHERE id = ?", postId);
		like(put("/api/posts/{id}/like", postId), author)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("POST_NOT_FOUND"));
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions list(MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request);
	}

	private ResultActions like(MockHttpServletRequestBuilder request, TestUser user) throws Exception {
		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, user.bearer()));
	}

	/** @param extra JSON에 덧붙일 필드 (예: "tags":[...]), 없으면 null */
	private Long write(String type, Long genre, String extra) throws Exception {
		String json = """
			{"type":"%s","title":"제목","body":"본문","genreId":%d%s}
			""".formatted(type, genre, extra == null ? "" : "," + extra);
		return data(mockMvc.perform(post("/api/posts").header(HttpHeaders.AUTHORIZATION, author.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isCreated()))
			.path("postId").asLong();
	}

	private Long insertGenre(String name, String genreSlug, Long parentId) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO genres (name, slug, parent_id, sort_order, is_active) VALUES (?, ?, ?, 0, true) RETURNING id
			""", Long.class, name, genreSlug, parentId);
	}

	private String saveTrack(String appleId, LocalDate date) {
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범", "가수", date, null, null, null, 1, true,
			List.of(), null, null, null);
		catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, "곡", "가수", "앨범", 180_000L,
			date, null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + key, "가수", null, null))));
		return appleId;
	}
}
