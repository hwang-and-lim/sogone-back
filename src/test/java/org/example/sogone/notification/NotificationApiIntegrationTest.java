package org.example.sogone.notification;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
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

/**
 * 알림 생성(글·리뷰·댓글 좋아요, 댓글, 팔로우), 좋아요 묶기, 목록·안 읽은 수·읽음 통합 테스트
 */
class NotificationApiIntegrationTest extends IntegrationTestSupport {

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String key;
	private Long genreId;
	private TestUser author;
	private TestUser fan;
	private Long postId;

	@BeforeEach
	void setUp() throws Exception {
		key = UUID.randomUUID().toString().substring(0, 8);
		genreId = jdbcTemplate.queryForObject(
			"INSERT INTO genres (name, slug, sort_order, is_active) VALUES (?, ?, 0, true) RETURNING id",
			Long.class, "장르 " + key, "nt-" + key);
		author = newUser();
		fan = newUser();
		postId = data(mockMvc.perform(post("/api/posts").header(HttpHeaders.AUTHORIZATION, author.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"type\":\"TALK\",\"title\":\"제목\",\"body\":\"본문\",\"genreId\":%d}".formatted(genreId)))
			.andExpect(status().isCreated())).path("postId").asLong();
	}

	/* ========================= 생성 ========================= */

	@Test
	void 글_좋아요는_작성자에게_알림이_가고_outbox에_푸시_요청이_남는다() throws Exception {
		put("/api/posts/{id}/like", postId, fan);

		list(author)
			.andExpect(jsonPath("$.data.totalElements").value(1))
			.andExpect(jsonPath("$.data.content[0].type").value("POST_LIKE"))
			.andExpect(jsonPath("$.data.content[0].actor.userId").value(fan.id()))
			.andExpect(jsonPath("$.data.content[0].target.type").value("POST"))
			.andExpect(jsonPath("$.data.content[0].target.id").value(postId))
			.andExpect(jsonPath("$.data.content[0].target.appleId").doesNotExist())
			.andExpect(jsonPath("$.data.content[0].message", endsWith("님이 회원님의 글을 좋아해요")))
			.andExpect(jsonPath("$.data.content[0].read").value(false));

		assertThat(jdbcTemplate.queryForObject("""
			SELECT count(*) FROM outbox_events o JOIN notifications n ON o.aggregate_id = n.id::text
			WHERE o.aggregate_type = 'NOTIFICATION' AND n.user_id = ? AND o.payload ->> 'type' = 'POST_LIKE'
			""", Integer.class, author.id())).isEqualTo(1);
	}

	@Test
	void 자기_행동과_차단_관계면_알림이_없다() throws Exception {
		put("/api/posts/{id}/like", postId, author);   // 내 글 좋아요
		TestUser blocked = newUser();
		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", author.id(), blocked.id());
		put("/api/posts/{id}/like", postId, blocked);

		list(author).andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 한_시간_안의_좋아요는_하나로_묶이고_다시_안_읽음이_된다() throws Exception {
		put("/api/posts/{id}/like", postId, fan);
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/notifications/read-all")
			.header(HttpHeaders.AUTHORIZATION, author.bearer())).andExpect(status().isNoContent());
		TestUser second = newUser();
		TestUser third = newUser();
		put("/api/posts/{id}/like", postId, second);
		put("/api/posts/{id}/like", postId, third);
		// 같은 사람이 취소 후 다시 눌러도 사람 수는 그대로
		mockMvc.perform(delete("/api/posts/{id}/like", postId).header(HttpHeaders.AUTHORIZATION, third.bearer()));
		put("/api/posts/{id}/like", postId, third);

		list(author)
			.andExpect(jsonPath("$.data.totalElements").value(1))
			.andExpect(jsonPath("$.data.content[0].actor.userId").value(third.id()))
			.andExpect(jsonPath("$.data.content[0].message", containsString("님 외 2명이 회원님의 글을 좋아해요")))
			.andExpect(jsonPath("$.data.content[0].read").value(false));

		// 1시간이 지난 알림에는 묶지 않고 새로 만든다
		jdbcTemplate.update("UPDATE notifications SET created_at = now() - interval '2 hours' WHERE user_id = ?", author.id());
		put("/api/posts/{id}/like", postId, newUser());
		list(author).andExpect(jsonPath("$.data.totalElements").value(2));
	}

	@Test
	void 댓글은_글_작성자와_부모_댓글_작성자에게_간다() throws Exception {
		TestUser replier = newUser();
		Long commentId = data(comment(fan, "{\"body\":\"댓글\"}")).path("commentId").asLong();
		comment(replier, "{\"body\":\"답글\",\"parentId\":" + commentId + "}");
		comment(author, "{\"body\":\"작성자 답글\",\"parentId\":" + commentId + "}");   // 내 글 → 글 작성자 알림 없음

		list(author)
			.andExpect(jsonPath("$.data.totalElements").value(2))
			.andExpect(jsonPath("$.data.content[*].type", everyItem(is("COMMENT"))));
		list(fan)
			.andExpect(jsonPath("$.data.totalElements").value(2))
			.andExpect(jsonPath("$.data.content[0].message", endsWith("님이 회원님의 댓글에 답글을 남겼어요")))
			.andExpect(jsonPath("$.data.content[0].target.id").value(postId));

		// 댓글 좋아요 → 댓글 작성자, target에 글 id
		put("/api/comments/{id}/like", commentId, author);
		list(fan)
			.andExpect(jsonPath("$.data.content[0].type").value("COMMENT_LIKE"))
			.andExpect(jsonPath("$.data.content[0].target.type").value("COMMENT"))
			.andExpect(jsonPath("$.data.content[0].target.postId").value(postId));
	}

	@Test
	void 리뷰_좋아요와_팔로우_알림() throws Exception {
		String appleId = saveTrack("NT" + key);
		Long trackId = jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class, appleId);
		Long ratingId = jdbcTemplate.queryForObject("""
			INSERT INTO track_ratings (user_id, track_id, score, review) VALUES (?, ?, 8, '좋아요') RETURNING id
			""", Long.class, author.id(), trackId);

		put("/api/track-ratings/{id}/like", ratingId, fan);
		put("/api/users/{id}/follow", author.id(), fan).andExpect(status().isNoContent());
		put("/api/users/{id}/follow", author.id(), fan);   // 이미 팔로우 → 새 알림 없음

		list(author)
			.andExpect(jsonPath("$.data.totalElements").value(2))
			.andExpect(jsonPath("$.data.content[0].type").value("FOLLOW"))
			.andExpect(jsonPath("$.data.content[0].target.type").value("USER"))
			.andExpect(jsonPath("$.data.content[0].target.id").value(fan.id()))
			.andExpect(jsonPath("$.data.content[1].type").value("REVIEW_LIKE"))
			.andExpect(jsonPath("$.data.content[1].target.type").value("TRACK_REVIEW"))
			.andExpect(jsonPath("$.data.content[1].target.appleId").value(appleId));
	}

	/* ========================= 목록·읽음 ========================= */

	@Test
	void 안_읽은_수와_읽음_처리가_me와_맞는다() throws Exception {
		put("/api/posts/{id}/like", postId, fan);
		put("/api/users/{id}/follow", author.id(), fan);
		jdbcTemplate.update("""
			INSERT INTO notifications (user_id, type, message, created_at) VALUES (?, 'SYSTEM', '오래된 공지', now() - interval '91 days')
			""", author.id());

		unread(author).andExpect(jsonPath("$.data.count").value(2));
		mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(jsonPath("$.data.unreadNotificationCount").value(2));
		list(author).andExpect(jsonPath("$.data.totalElements").value(2));   // 90일 지난 알림은 안 보임

		Long first = jdbcTemplate.queryForObject(
			"SELECT id FROM notifications WHERE user_id = ? AND type = 'POST_LIKE'", Long.class, author.id());
		put("/api/notifications/{id}/read", first, author).andExpect(status().isNoContent());
		put("/api/notifications/{id}/read", first, author).andExpect(status().isNoContent());
		unread(author).andExpect(jsonPath("$.data.count").value(1));

		put("/api/notifications/{id}/read", first, fan)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("NOTIFICATION_NOT_FOUND"));
		mockMvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
	}

	@Test
	void 탈퇴한_사용자의_행동은_탈퇴한_사용자로_보인다() throws Exception {
		put("/api/posts/{id}/like", postId, fan);
		jdbcTemplate.update("UPDATE users SET status = 'DELETED', deleted_at = now() WHERE id = ?", fan.id());

		list(author).andExpect(jsonPath("$.data.content[0].actor.nickname").value("탈퇴한 사용자"));
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions put(String url, Long id, TestUser user) throws Exception {
		return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url, id)
			.header(HttpHeaders.AUTHORIZATION, user.bearer()));
	}

	private ResultActions comment(TestUser user, String json) throws Exception {
		return mockMvc.perform(post("/api/posts/{id}/comments", postId).header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isCreated());
	}

	private ResultActions list(TestUser user) throws Exception {
		return mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(status().isOk());
	}

	private ResultActions unread(TestUser user) throws Exception {
		return mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, user.bearer()));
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
