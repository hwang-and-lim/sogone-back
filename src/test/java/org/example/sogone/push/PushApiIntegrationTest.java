package org.example.sogone.push;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.outbox.OutboxProcessor;
import org.example.sogone.push.client.PushGateway;
import org.example.sogone.push.client.PushMessage;
import org.example.sogone.push.client.PushResult;
import org.example.sogone.push.client.PushSendException;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 푸시 토큰 등록 (POST /api/auth/push-token), outbox 처리 배치와 알림 푸시 발송 통합 테스트.
 * 실제 FCM·APNs 대신 PushGateway를 mock으로 둔다
 */
class PushApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	PushGateway pushGateway;

	@Autowired
	OutboxProcessor outboxProcessor;

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String key;
	private Long genreId;

	@BeforeEach
	void setUp() {
		key = UUID.randomUUID().toString().substring(0, 8);
		genreId = jdbcTemplate.queryForObject(
			"INSERT INTO genres (name, slug, sort_order, is_active) VALUES (?, ?, 0, true) RETURNING id",
			Long.class, "장르 " + key, "pu-" + key);
		given(pushGateway.send(anyString(), any())).willReturn(PushResult.SENT);
	}

	/* ========================= 푸시 토큰 ========================= */

	@Test
	void 토큰을_등록하고_null로_지운다() throws Exception {
		Device device = newDevice();

		register(device.refreshToken, "token-" + key).andExpect(status().isNoContent());
		assertThat(pushToken(device.sessionId)).isEqualTo("token-" + key);

		register(device.refreshToken, null).andExpect(status().isNoContent());
		assertThat(pushToken(device.sessionId)).isNull();
	}

	@Test
	void 같은_기기에서_계정을_바꾸면_토큰은_새_세션에만_남는다() throws Exception {
		Device before = newDevice();
		Device after = newDevice();
		register(before.refreshToken, "shared-" + key);

		register(after.refreshToken, "shared-" + key).andExpect(status().isNoContent());

		assertThat(pushToken(before.sessionId)).isNull();
		assertThat(pushToken(after.sessionId)).isEqualTo("shared-" + key);
	}

	@Test
	void 없거나_만료된_refresh_token이면_401() throws Exception {
		register("no-such-token", "t-" + key)
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("INVALID_REFRESH_TOKEN"));

		Device device = newDevice();
		jdbcTemplate.update("UPDATE user_sessions SET expires_at = now() - interval '1 minute' WHERE id = ?",
			device.sessionId);
		register(device.refreshToken, "t-" + key).andExpect(status().isUnauthorized());
	}

	/* ========================= 알림 푸시 ========================= */

	@Test
	void 알림이_생기면_받는_사람의_기기로_한_번만_보낸다() throws Exception {
		Device author = newDevice();
		register(author.refreshToken, "ios-" + key);
		Long postId = likedPostOf(author);

		outboxProcessor.run();
		outboxProcessor.run();   // 다시 돌려도 같은 이벤트는 처리하지 않음

		ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
		verify(pushGateway, times(1)).send(eq("IOS"), message.capture());
		assertThat(message.getValue().token()).isEqualTo("ios-" + key);
		assertThat(message.getValue().body()).endsWith("님이 회원님의 글을 좋아해요");
		assertThat(message.getValue().data()).containsEntry("type", "POST_LIKE")
			.containsEntry("targetType", "POST").containsEntry("targetId", String.valueOf(postId));
		assertThat(eventColumn(author.userId, "published_at IS NOT NULL")).isTrue();
	}

	@Test
	void 좋아요_푸시를_끄면_보내지_않고_처리_완료로_남긴다() throws Exception {
		Device author = newDevice();
		register(author.refreshToken, "off-" + key);
		jdbcTemplate.update("UPDATE users SET push_like = false WHERE id = ?", author.userId);
		likedPostOf(author);

		outboxProcessor.run();

		verify(pushGateway, never()).send(anyString(), argThat(m -> m.token().equals("off-" + key)));
		assertThat(eventColumn(author.userId, "published_at IS NOT NULL")).isTrue();
	}

	@Test
	void 무효_토큰이면_세션의_토큰을_비운다() throws Exception {
		Device author = newDevice();
		register(author.refreshToken, "dead-" + key);
		given(pushGateway.send(anyString(), argThat(m -> m != null && m.token().equals("dead-" + key))))
			.willReturn(PushResult.INVALID_TOKEN);
		likedPostOf(author);

		outboxProcessor.run();

		assertThat(pushToken(author.sessionId)).isNull();
	}

	@Test
	void 발송이_실패하면_뒤로_미뤄_다시_시도하고_한도를_넘으면_포기한다() throws Exception {
		Device author = newDevice();
		register(author.refreshToken, "flaky-" + key);
		given(pushGateway.send(anyString(), argThat(m -> m != null && m.token().equals("flaky-" + key))))
			.willThrow(new PushSendException("503"));
		likedPostOf(author);

		outboxProcessor.run();

		assertThat(eventColumn(author.userId, "retry_count = 1 AND published_at IS NULL AND failed_at IS NULL"
			+ " AND next_attempt_at > now() AND last_error LIKE '%503%'")).isTrue();

		// 마지막 시도: 이미 7번 실패했고 시각이 됨 → 8번째도 실패하면 포기
		jdbcTemplate.update("""
			UPDATE outbox_events SET retry_count = 7, next_attempt_at = now()
			WHERE aggregate_type = 'NOTIFICATION' AND (payload ->> 'userId')::bigint = ?
			""", author.userId);
		outboxProcessor.run();
		assertThat(eventColumn(author.userId, "failed_at IS NOT NULL AND retry_count = 8")).isTrue();
	}

	/* ========================= 추천 이벤트 ========================= */

	@Test
	void 곡을_평가하면_RatingCreated_바꾸면_RatingChanged가_기록되고_처리된다() throws Exception {
		Device rater = newDevice();
		String appleId = saveTrack("PU" + key);
		rate(rater, appleId, 8);
		rate(rater, appleId, 6);

		assertThat(jdbcTemplate.queryForList("""
			SELECT event_type FROM outbox_events WHERE aggregate_type = 'TRACK_RATING'
			  AND (payload ->> 'userId')::bigint = ? ORDER BY id
			""", String.class, rater.userId)).containsExactly("RatingCreated", "RatingChanged");

		outboxProcessor.run();
		assertThat(jdbcTemplate.queryForObject("""
			SELECT bool_and(published_at IS NOT NULL) FROM outbox_events
			WHERE aggregate_type = 'TRACK_RATING' AND (payload ->> 'userId')::bigint = ?
			""", Boolean.class, rater.userId)).isTrue();
	}

	/* ========================= 헬퍼 ========================= */

	private record Device(Long userId, String accessToken, String refreshToken, Long sessionId) {
	}

	/** 이메일 가입 (iOS 앱 응답에는 refresh token이 본문에 온다) */
	private Device newDevice() throws Exception {
		String email = uniqueEmail();
		var body = data(signup(email, "IOS"));
		Long userId = jdbcTemplate.queryForObject("SELECT user_id FROM user_auth_providers WHERE email = ?",
			Long.class, email);
		Long sessionId = jdbcTemplate.queryForObject("SELECT max(id) FROM user_sessions WHERE user_id = ?",
			Long.class, userId);
		return new Device(userId, body.path("accessToken").asString(), body.path("refreshToken").asString(), sessionId);
	}

	private ResultActions register(String refreshToken, String pushToken) throws Exception {
		String json = pushToken == null
			? "{\"refreshToken\":\"%s\",\"pushToken\":null}".formatted(refreshToken)
			: "{\"refreshToken\":\"%s\",\"pushToken\":\"%s\"}".formatted(refreshToken, pushToken);
		return mockMvc.perform(post("/api/auth/push-token").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	/** author가 글을 쓰고 다른 사람이 좋아요 → author에게 POST_LIKE 알림 */
	private Long likedPostOf(Device author) throws Exception {
		Long postId = data(mockMvc.perform(post("/api/posts").header(HttpHeaders.AUTHORIZATION, "Bearer " + author.accessToken)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"type\":\"TALK\",\"title\":\"제목\",\"body\":\"본문\",\"genreId\":%d}".formatted(genreId)))
			.andExpect(status().isCreated())).path("postId").asLong();
		mockMvc.perform(put("/api/posts/{id}/like", postId).header(HttpHeaders.AUTHORIZATION, newUser().bearer()))
			.andExpect(status().isOk());
		return postId;
	}

	private void rate(Device user, String appleId, int score) throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/rating", appleId).header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken)
			.contentType(MediaType.APPLICATION_JSON).content("{\"score\":" + score + "}"))
			.andExpect(status().isOk());
	}

	private String pushToken(Long sessionId) {
		return jdbcTemplate.queryForObject("SELECT push_token FROM user_sessions WHERE id = ?", String.class, sessionId);
	}

	/** 이 사용자에게 간 알림 푸시 이벤트가 조건을 만족하는지 */
	private boolean eventColumn(Long userId, String condition) {
		return Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
			SELECT bool_and(%s) FROM outbox_events
			WHERE aggregate_type = 'NOTIFICATION' AND (payload ->> 'userId')::bigint = ?
			""".formatted(condition), Boolean.class, userId));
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
