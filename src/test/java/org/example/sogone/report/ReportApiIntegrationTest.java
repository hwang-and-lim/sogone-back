package org.example.sogone.report;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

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

import tools.jackson.databind.JsonNode;

class ReportApiIntegrationTest extends IntegrationTestSupport {
	@Autowired
	private CatalogUpsertService catalogUpsertService;

	private String key;
	private TestUser author;

	@BeforeEach
	void setUp() throws Exception {
		key = UUID.randomUUID().toString().substring(0, 8);
		author = newUser();
	}

	/* ========================= 신고 ========================= */

	@Test
	void 글을_신고하면_201_같은_대상을_다시_신고하면_409() throws Exception {
		Long postId = writePost(author);
		TestUser reporter = newUser();

		JsonNode created = data(report(reporter, "POST", postId, "PROMO", "광고 링크만 있어요")
			.andExpect(status().isCreated()));
		assertThat(created.path("reportId").asLong()).isPositive();
		assertThat(jdbcTemplate.queryForObject("""
			SELECT reason || ':' || detail || ':' || status FROM reports WHERE id = ?""", String.class,
			created.path("reportId").asLong())).isEqualTo("PROMO:광고 링크만 있어요:PENDING");

		report(reporter, "POST", postId, "SPAM", null)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("ALREADY_REPORTED"));
	}

	@Test
	void 내_콘텐츠나_나_자신은_400_없는_대상은_404() throws Exception {
		Long postId = writePost(author);

		report(author, "POST", postId, "SPAM", null)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("CANNOT_REPORT_SELF"));
		report(author, "USER", author.id(), "ABUSE", null)
			.andExpect(jsonPath("$.data.code").value("CANNOT_REPORT_SELF"));
		report(author, "POST", Long.MAX_VALUE, "SPAM", null)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("POST_NOT_FOUND"));
		report(author, "TRACK_REVIEW", Long.MAX_VALUE, "SPAM", null)
			.andExpect(jsonPath("$.data.code").value("REVIEW_NOT_FOUND"));
	}

	@Test
	void ETC는_detail이_필요하고_잘못된_값은_400() throws Exception {
		Long postId = writePost(author);
		TestUser reporter = newUser();

		report(reporter, "POST", postId, "ETC", "  ").andExpect(status().isBadRequest());
		report(reporter, "POST", postId, "BORING", null).andExpect(status().isBadRequest());
		report(reporter, "POST", postId, "SPAM", "x".repeat(501)).andExpect(status().isBadRequest());
		report(reporter, "POST", postId, "ETC", "기타 사유").andExpect(status().isCreated());
	}

	@Test
	void 글은_세_번째_신고에_자동으로_가려지고_신고도_BLINDED() throws Exception {
		Long postId = writePost(author);
		TestUser viewer = newUser();

		report(newUser(), "POST", postId, "SPAM", null).andExpect(status().isCreated());
		report(newUser(), "POST", postId, "SPAM", null).andExpect(status().isCreated());
		assertThat(postStatus(postId)).isEqualTo("NORMAL");
		mockMvc.perform(get("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, viewer.bearer()))
			.andExpect(status().isOk());

		report(newUser(), "POST", postId, "ABUSE", null).andExpect(status().isCreated());

		assertThat(postStatus(postId)).isEqualTo("BLINDED");
		assertThat(jdbcTemplate.queryForList("""
			SELECT DISTINCT status FROM reports WHERE target_type = 'POST' AND target_id = ?""", String.class, postId))
			.containsExactly("BLINDED");
		mockMvc.perform(get("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, viewer.bearer()))
			.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isOk());
	}

	@Test
	void 댓글도_세_번째_신고에_가려진다() throws Exception {
		Long postId = writePost(newUser());
		Long commentId = jdbcTemplate.queryForObject("""
			INSERT INTO comments (post_id, user_id, body) VALUES (?, ?, '댓글') RETURNING id""", Long.class,
			postId, author.id());

		for (int i = 0; i < 3; i++) {
			report(newUser(), "COMMENT", commentId, "HATE", null).andExpect(status().isCreated());
		}
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM comments WHERE id = ?", String.class, commentId))
			.isEqualTo("BLINDED");
	}

	@Test
	void 리뷰는_세_번째_신고에_가려지고_리뷰_목록에서_빠진다() throws Exception {
		String appleId = saveTrack();
		rate(author, appleId);
		mockMvc.perform(put("/api/tracks/{id}/rating/review", appleId).header(HttpHeaders.AUTHORIZATION, author.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"review\":\"좋아요\"}"))
			.andExpect(status().isOk());
		Long ratingId = jdbcTemplate.queryForObject("""
			SELECT r.id FROM track_ratings r JOIN tracks t ON t.id = r.track_id WHERE t.apple_id = ? AND r.user_id = ?""",
			Long.class, appleId, author.id());
		assertThat(reviewCount(appleId)).isEqualTo(1);

		for (int i = 0; i < 3; i++) {
			report(newUser(), "TRACK_REVIEW", ratingId, "ABUSE", null).andExpect(status().isCreated());
		}

		assertThat(jdbcTemplate.queryForObject("SELECT review_status FROM track_ratings WHERE id = ?", String.class,
			ratingId)).isEqualTo("BLINDED");
		assertThat(reviewCount(appleId)).isZero();
	}

	@Test
	void 컬렉션은_세_번째_신고에_가려져_남에게_404_주인은_볼_수_있다() throws Exception {
		Long collectionId = jdbcTemplate.queryForObject("""
			INSERT INTO collections (user_id, title) VALUES (?, '모음') RETURNING id""", Long.class, author.id());
		TestUser viewer = newUser();

		for (int i = 0; i < 3; i++) {
			report(newUser(), "COLLECTION", collectionId, "SPAM", null).andExpect(status().isCreated());
		}

		mockMvc.perform(get("/api/collections/{id}", collectionId).header(HttpHeaders.AUTHORIZATION, viewer.bearer()))
			.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/collections/{id}", collectionId).header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isOk());
		mockMvc.perform(get("/api/users/{id}/collections", author.id()).header(HttpHeaders.AUTHORIZATION, viewer.bearer()))
			.andExpect(jsonPath("$.data.content.length()").value(0));
	}

	@Test
	void 사용자_신고는_자동_블라인드하지_않는다() throws Exception {
		for (int i = 0; i < 3; i++) {
			report(newUser(), "USER", author.id(), "ABUSE", null).andExpect(status().isCreated());
		}

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, author.id()))
			.isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForList("""
			SELECT DISTINCT status FROM reports WHERE target_type = 'USER' AND target_id = ?""", String.class,
			author.id())).containsExactly("PENDING");
	}

	/* ========================= 곡 정보 오류 ========================= */

	@Test
	void 곡_정보_오류는_24시간에_한_번() throws Exception {
		String appleId = saveTrack();

		JsonNode created = data(trackError(author, appleId, """
			{"errorType":"WRONG_LINK","service":"MELON","memo":"리마스터 버전이 열려요"}""")
			.andExpect(status().isCreated()));
		Long reportId = created.path("reportId").asLong();
		assertThat(jdbcTemplate.queryForObject("""
			SELECT error_type || ':' || service || ':' || memo || ':' || status FROM track_error_reports WHERE id = ?""",
			String.class, reportId)).isEqualTo("WRONG_LINK:MELON:리마스터 버전이 열려요:PENDING");

		trackError(author, appleId, "{\"errorType\":\"WRONG_TITLE\"}")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("ALREADY_REPORTED"));
		trackError(newUser(), appleId, "{\"errorType\":\"WRONG_TITLE\"}").andExpect(status().isCreated());

		jdbcTemplate.update("UPDATE track_error_reports SET created_at = now() - INTERVAL '25 hours' WHERE id = ?",
			reportId);
		trackError(author, appleId, "{\"errorType\":\"WRONG_ALBUM\",\"service\":\"MELON\"}")
			.andExpect(status().isCreated());
		assertThat(jdbcTemplate.queryForObject("""
			SELECT service FROM track_error_reports WHERE user_id = ? AND error_type = 'WRONG_ALBUM'""", String.class,
			author.id())).isNull();
	}

	@Test
	void 바로가기_오류는_서비스가_필요하다() throws Exception {
		String appleId = saveTrack();

		trackError(author, appleId, "{\"errorType\":\"NOT_FOUND\"}").andExpect(status().isBadRequest());
		trackError(author, appleId, "{\"errorType\":\"WRONG_LINK\",\"service\":\"BUGS\"}")
			.andExpect(status().isBadRequest());
		trackError(author, appleId, "{\"errorType\":\"NOT_FOUND\",\"service\":\"SPOTIFY\"}")
			.andExpect(status().isCreated());
		mockMvc.perform(post("/api/tracks/{id}/error-reports", appleId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"errorType\":\"WRONG_TITLE\"}")).andExpect(status().isUnauthorized());
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions report(TestUser who, String type, Long targetId, String reason, String detail)
		throws Exception {
		String body = objectMapper.writeValueAsString(detail == null
			? java.util.Map.of("targetType", type, "targetId", targetId, "reason", reason)
			: java.util.Map.of("targetType", type, "targetId", targetId, "reason", reason, "detail", detail));
		return mockMvc.perform(post("/api/reports").header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions trackError(TestUser who, String appleId, String body) throws Exception {
		return mockMvc.perform(post("/api/tracks/{id}/error-reports", appleId)
			.header(HttpHeaders.AUTHORIZATION, who.bearer()).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private Long writePost(TestUser who) {
		Long genreId = jdbcTemplate.queryForObject("SELECT id FROM genres ORDER BY id LIMIT 1", Long.class);
		return jdbcTemplate.queryForObject("""
			INSERT INTO posts (user_id, type, genre_id, title, body) VALUES (?, 'TALK', ?, '제목', '본문') RETURNING id""",
			Long.class, who.id(), genreId);
	}

	private String postStatus(Long postId) {
		return jdbcTemplate.queryForObject("SELECT status FROM posts WHERE id = ?", String.class, postId);
	}

	private String saveTrack() {
		String appleId = "rp" + key;
		LocalDate date = LocalDate.of(2024, 1, 1);
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범", "가수", date, null, null, null, 1, true,
			List.of(), null, null, null);
		catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, "곡", "가수", "앨범", 180_000L, date, null,
			null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + key, "가수", null, null))));
		return appleId;
	}

	private void rate(TestUser who, String appleId) throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/rating", appleId).header(HttpHeaders.AUTHORIZATION, who.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"score\":8}"))
			.andExpect(status().isOk());
	}

	private int reviewCount(String appleId) throws Exception {
		return data(mockMvc.perform(get("/api/tracks/{id}/reviews", appleId)).andExpect(status().isOk()))
			.path("content").size();
	}
}
