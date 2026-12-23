package org.example.sogone.community;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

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

/**
 * 곡 상세의 "이 곡이 추천된 글", 베스트 답변(최상위 댓글만), 글·댓글 도배 방지 통합 테스트.
 * 도배 방지 한도는 테스트 설정으로 1000이라, Redis 카운터를 한도까지 채워 두고 확인한다
 */
class PostExtrasApiIntegrationTest extends IntegrationTestSupport {
	private static final int TEST_LIMIT = 1000;

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String key;
	private Long genreId;
	private TestUser author;

	@BeforeEach
	void setUp() throws Exception {
		key = UUID.randomUUID().toString().substring(0, 8);
		genreId = jdbcTemplate.queryForObject(
			"INSERT INTO genres (name, slug, sort_order, is_active) VALUES (?, ?, 0, true) RETURNING id",
			Long.class, "장르 " + key, "pe-" + key);
		author = newUser();
	}

	/* ========================= 이 곡이 추천된 글 ========================= */

	@Test
	void 곡을_첨부한_정상_글만_최신순으로_나온다() throws Exception {
		String track = saveTrack("PT" + key);
		Long first = write(author, "\"attachments\":[{\"trackAppleId\":\"" + track + "\"}]");
		Long second = write(author, "\"attachments\":[{\"albumAppleId\":\"AL" + track + "\"},{\"trackAppleId\":\"" + track + "\"}]");
		Long deleted = write(author, "\"attachments\":[{\"trackAppleId\":\"" + track + "\"}]");
		write(author, null);   // 첨부 없음
		jdbcTemplate.update("UPDATE posts SET deleted_at = now() WHERE id = ?", deleted);

		mockMvc.perform(get("/api/tracks/{id}/posts", track))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.totalElements").value(2))
			.andExpect(jsonPath("$.data.content[*].postId").value(contains(second.intValue(), first.intValue())))
			.andExpect(jsonPath("$.data.content[0].attachments", hasSize(2)));
		// DB에 없는 곡은 빈 목록
		mockMvc.perform(get("/api/tracks/{id}/posts", "none-" + key))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content").isEmpty());
	}

	/* ========================= 베스트 답변 ========================= */

	@Test
	void 대댓글은_좋아요가_많아도_베스트_답변이_아니다() throws Exception {
		Long postId = write(author, null, "REQUEST");
		TestUser other = newUser();
		Long top = comment(other, postId, "{\"body\":\"최상위\"}");
		Long reply = comment(other, postId, "{\"body\":\"답글\",\"parentId\":" + top + "}");
		like(author, reply);
		like(newUser(), reply);
		like(author, top);

		mockMvc.perform(get("/api/posts/{id}", postId))
			.andExpect(jsonPath("$.data.bestComment.commentId").value(top));
	}

	/* ========================= 도배 방지 ========================= */

	@Test
	void 글_한도를_넘으면_429와_Retry_After() throws Exception {
		redisTemplate.opsForValue().set("rate:post:" + author.id(), String.valueOf(TEST_LIMIT - 1), Duration.ofMinutes(10));
		create(author).andExpect(status().isCreated());   // 한도 안 (1000번째)

		create(author)
			.andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.data.code").value("TOO_MANY_REQUESTS"))
			.andExpect(header().string(HttpHeaders.RETRY_AFTER, matchesPattern("[1-9][0-9]*")));

		create(newUser()).andExpect(status().isCreated());   // 다른 사용자는 영향 없음
	}

	@Test
	void 댓글_한도를_넘으면_429() throws Exception {
		Long postId = write(author, null);
		TestUser commenter = newUser();
		redisTemplate.opsForValue().set("rate:comment:" + commenter.id(), String.valueOf(TEST_LIMIT), Duration.ofMinutes(1));

		mockMvc.perform(post("/api/posts/{id}/comments", postId).header(HttpHeaders.AUTHORIZATION, commenter.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"도배\"}"))
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists(HttpHeaders.RETRY_AFTER));
	}

	@Test
	void 만료_시간이_빠진_카운터는_새_창으로_다시_만료를_건다() throws Exception {
		redisTemplate.opsForValue().set("rate:post:" + author.id(), "5");   // TTL 없음
		create(author).andExpect(status().isCreated());

		org.assertj.core.api.Assertions.assertThat(redisTemplate.getExpire("rate:post:" + author.id())).isPositive();
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions create(TestUser user) throws Exception {
		return mockMvc.perform(post("/api/posts").header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"type\":\"TALK\",\"title\":\"제목\",\"body\":\"본문\",\"genreId\":%d}".formatted(genreId)));
	}

	private Long write(TestUser user, String extra) throws Exception {
		return write(user, extra, "TALK");
	}

	private Long write(TestUser user, String extra, String type) throws Exception {
		String json = "{\"type\":\"%s\",\"title\":\"제목\",\"body\":\"본문\",\"genreId\":%d%s}"
			.formatted(type, genreId, extra == null ? "" : "," + extra);
		return data(mockMvc.perform(post("/api/posts").header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isCreated()))
			.path("postId").asLong();
	}

	private Long comment(TestUser user, Long postId, String json) throws Exception {
		return data(mockMvc.perform(post("/api/posts/{id}/comments", postId).header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isCreated()))
			.path("commentId").asLong();
	}

	private void like(TestUser user, Long commentId) throws Exception {
		mockMvc.perform(put("/api/comments/{id}/like", commentId).header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(status().isOk());
	}

	private String saveTrack(String appleId) {
		LocalDate date = LocalDate.of(2024, 1, 1);
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범", "가수", date, null, null, null, 1, true,
			List.of(), null, null, null);
		catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, "곡", "가수", "앨범", 180_000L,
			date, null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + key, "가수", null, null))));
		return appleId;
	}
}
