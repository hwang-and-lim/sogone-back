package org.example.sogone.admin;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.example.sogone.admin.sanction.SanctionExpiryBatch;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import tools.jackson.databind.JsonNode;

class AdminUserApiIntegrationTest extends IntegrationTestSupport {
	@Autowired
	private SanctionExpiryBatch sanctionExpiryBatch;

	private TestUser admin;
	private TestUser user;

	@BeforeEach
	void setUp() throws Exception {
		admin = newAdmin();
		user = newUser();
	}

	/* ========================= 검색·상세 ========================= */

	@Test
	void 이메일_닉네임_id로_찾고_상태로_거른다() throws Exception {
		String nickname = jdbcTemplate.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, user.id());

		JsonNode byEmail = data(as(admin, get("/api/admin/users").param("q", user.email().toUpperCase()))
			.andExpect(status().isOk()));
		assertThat(byEmail.path("totalElements").asLong()).isEqualTo(1);
		JsonNode row = byEmail.path("content").get(0);
		assertThat(row.path("userId").asLong()).isEqualTo(user.id());
		assertThat(row.path("email").asString()).isEqualTo(user.email());
		assertThat(row.path("role").asString()).isEqualTo("USER");
		assertThat(row.path("status").asString()).isEqualTo("ACTIVE");
		assertThat(row.path("reportedCount").asInt()).isZero();

		JsonNode byNickname = data(as(admin, get("/api/admin/users").param("q", nickname.substring(5))));
		assertThat(byNickname.path("content").get(0).path("userId").asLong()).isEqualTo(user.id());
		JsonNode byId = data(as(admin, get("/api/admin/users").param("q", user.id().toString())));
		assertThat(byId.path("content").findValuesAsString("userId")).contains(user.id().toString());

		// %·_는 글자 그대로 찾는다
		assertThat(data(as(admin, get("/api/admin/users").param("q", "%"))).path("totalElements").asLong()).isZero();
		assertThat(data(as(admin, get("/api/admin/users").param("q", user.email()).param("status", "RESTRICTED")))
			.path("totalElements").asLong()).isZero();
		as(admin, get("/api/admin/users").param("status", "WHATEVER")).andExpect(status().isBadRequest());
		as(user, get("/api/admin/users")).andExpect(status().isForbidden());
	}

	@Test
	void 상세에_로그인_수단_통계_받은_신고_제재_이력_세션_수() throws Exception {
		TestUser reporter = newUser();
		Long postId = jdbcTemplate.queryForObject("""
			INSERT INTO posts (user_id, type, genre_id, title, body)
			VALUES (?, 'TALK', (SELECT id FROM genres ORDER BY id LIMIT 1), '제목', '본문') RETURNING id""",
			Long.class, user.id());
		as(reporter, post("/api/reports").contentType(MediaType.APPLICATION_JSON)
			.content("{\"targetType\":\"POST\",\"targetId\":%d,\"reason\":\"SPAM\"}".formatted(postId)))
			.andExpect(status().isCreated());
		sanction("{\"action\":\"WARNING\",\"reason\":\"광고\"}").andExpect(status().isCreated());

		JsonNode detail = data(as(admin, get("/api/admin/users/{id}", user.id())).andExpect(status().isOk()));
		assertThat(detail.path("user").path("reportedCount").asInt()).isEqualTo(1);
		assertThat(detail.path("providers").get(0).asString()).isEqualTo("LOCAL");
		assertThat(detail.path("stats").path("postCount").asInt()).isEqualTo(1);
		assertThat(detail.path("receivedReports").get(0).path("targetType").asString()).isEqualTo("POST");
		assertThat(detail.path("receivedReports").get(0).path("targetId").asLong()).isEqualTo(postId);
		assertThat(detail.path("sanctions").get(0).path("action").asString()).isEqualTo("WARNING");
		assertThat(detail.path("activeSessionCount").asInt()).isEqualTo(1);
		assertThat(detail.path("restrictedUntil").isNull()).isTrue();

		as(admin, get("/api/admin/users/{id}", Long.MAX_VALUE))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("USER_NOT_FOUND"));
	}

	/* ========================= 제재 ========================= */

	@Test
	void 기간_제한이면_쓰기가_막히고_세션이_끊기며_만료_배치가_풀어_준다() throws Exception {
		sanction("{\"action\":\"RESTRICTED\",\"durationDays\":1,\"reason\":\"욕설\"}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.status").value("APPLIED"));
		assertThat(sessions(user)).isZero();
		writeSomething(user)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.data.code").value("USER_RESTRICTED"));

		// 기간이 지나면 배치가 ACTIVE로 되돌린다
		jdbcTemplate.update("UPDATE users SET restricted_until = now() - interval '1 minute' WHERE id = ?", user.id());
		sanctionExpiryBatch.releaseExpired();
		assertThat(jdbcTemplate.queryForObject("SELECT status || ':' || (restricted_until IS NULL) FROM users WHERE id = ?",
			String.class, user.id())).isEqualTo("ACTIVE:true");
		writeSomething(user).andExpect(status().isCreated());
	}

	@Test
	void 영구_제한은_다른_운영자가_승인해야_적용된다() throws Exception {
		JsonNode requested = data(sanction("{\"action\":\"PERMANENT\",\"reason\":\"반복 사기\"}")
			.andExpect(status().isCreated()));
		assertThat(requested.path("status").asString()).isEqualTo("PENDING_APPROVAL");
		long sanctionId = requested.path("sanctionId").asLong();
		assertThat(userStatus()).isEqualTo("ACTIVE");

		as(admin, post("/api/admin/sanctions/{id}/approve", sanctionId))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.data.code").value("SAME_ADMIN"));

		TestUser second = newAdmin();
		as(second, post("/api/admin/sanctions/{id}/approve", sanctionId))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("APPLIED"));
		assertThat(userStatus()).isEqualTo("RESTRICTED");
		assertThat(jdbcTemplate.queryForObject("SELECT restricted_until IS NULL FROM users WHERE id = ?", Boolean.class,
			user.id())).isTrue();
		assertThat(jdbcTemplate.queryForObject("SELECT approved_by FROM user_sanctions WHERE id = ?", Long.class,
			sanctionId)).isEqualTo(second.id());
		assertThat(sessions(user)).isZero();
		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(*) FROM notifications WHERE user_id = ? AND type = 'SANCTION'", Integer.class, user.id()))
			.isEqualTo(1);

		as(second, post("/api/admin/sanctions/{id}/approve", sanctionId))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("ALREADY_HANDLED"));
		as(second, post("/api/admin/sanctions/{id}/approve", Long.MAX_VALUE))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("SANCTION_NOT_FOUND"));

		// 영구 제한은 만료 배치가 풀지 않는다
		sanctionExpiryBatch.releaseExpired();
		assertThat(userStatus()).isEqualTo("RESTRICTED");
	}

	@Test
	void 제한_해제는_LIFTED_기록을_남기고_제한_중이_아니면_400() throws Exception {
		lift("{\"reason\":\"오해\"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("NOT_RESTRICTED"));
		sanction("{\"action\":\"RESTRICTED\",\"durationDays\":30,\"reason\":\"욕설\"}").andExpect(status().isCreated());

		lift("{\"reason\":\"\"}").andExpect(status().isBadRequest());
		lift("{\"reason\":\"오해였음\"}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.status").value("APPLIED"));
		assertThat(userStatus()).isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForList("SELECT action FROM user_sanctions WHERE user_id = ? ORDER BY id",
			String.class, user.id())).containsExactly("RESTRICTED", "LIFTED");
		assertThat(jdbcTemplate.queryForObject("""
			SELECT action FROM admin_audit_logs WHERE target_type = 'USER' AND target_id = ? ORDER BY id DESC LIMIT 1""",
			String.class, user.id())).isEqualTo("SANCTION_LIFT");
	}

	/* ========================= 권한·강제 로그아웃 ========================= */

	@Test
	void 권한을_바꾸면_작업_기록이_남고_내_권한은_못_바꾼다() throws Exception {
		as(admin, put("/api/admin/users/{id}/role", user.id()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"role\":\"ADMIN\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.role").value("ADMIN"));
		assertThat(jdbcTemplate.queryForObject("SELECT role FROM users WHERE id = ?", String.class, user.id()))
			.isEqualTo("ADMIN");
		assertThat(jdbcTemplate.queryForObject("""
			SELECT before_value->>'role' || '>' || (after_value->>'role') FROM admin_audit_logs
			WHERE action = 'ROLE_CHANGE' AND target_id = ?""", String.class, user.id())).isEqualTo("USER>ADMIN");

		as(admin, put("/api/admin/users/{id}/role", admin.id()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"role\":\"USER\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("CANNOT_CHANGE_OWN_ROLE"));
		as(admin, put("/api/admin/users/{id}/role", user.id()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"role\":\"OWNER\"}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void 권한을_바꾼_사용자는_다시_로그인하면_바뀐_권한을_쓴다() throws Exception {
		changeRole("ADMIN");
		assertThat(dashboardStatusAfterLogin()).isEqualTo(200);

		changeRole("USER");
		assertThat(dashboardStatusAfterLogin()).isEqualTo(403);
	}

	private void changeRole(String role) throws Exception {
		as(admin, put("/api/admin/users/{id}/role", user.id()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"role\":\"%s\"}".formatted(role)))
			.andExpect(status().isOk());
	}

	private int dashboardStatusAfterLogin() throws Exception {
		String token = data(login(user.email(), PASSWORD, "IOS").andExpect(status().isOk())).path("accessToken").asString();
		return mockMvc.perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + token))
			.andReturn().getResponse().getStatus();
	}

	@Test
	void 강제_로그아웃은_모든_세션을_지운다() throws Exception {
		login(user.email(), PASSWORD, "WEB").andExpect(status().isOk());
		assertThat(sessions(user)).isEqualTo(2);

		as(admin, post("/api/admin/users/{id}/force-logout", user.id())).andExpect(status().isNoContent());
		assertThat(sessions(user)).isZero();
		assertThat(jdbcTemplate.queryForObject("""
			SELECT before_value->>'sessions' FROM admin_audit_logs WHERE action = 'FORCE_LOGOUT' AND target_id = ?""",
			String.class, user.id())).isEqualTo("2");
		as(admin, post("/api/admin/users/{id}/force-logout", Long.MAX_VALUE)).andExpect(status().isNotFound());
	}

	/* ========================= helpers ========================= */

	private ResultActions as(TestUser who, MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private ResultActions sanction(String body) throws Exception {
		return as(admin, post("/api/admin/users/{id}/sanctions", user.id()).contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private ResultActions lift(String body) throws Exception {
		return as(admin, post("/api/admin/users/{id}/sanctions/lift", user.id())
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions writeSomething(TestUser who) throws Exception {
		Long genreId = jdbcTemplate.queryForObject("SELECT id FROM genres ORDER BY id LIMIT 1", Long.class);
		return as(who, post("/api/posts").contentType(MediaType.APPLICATION_JSON)
			.content("{\"type\":\"TALK\",\"title\":\"제목\",\"body\":\"본문\",\"genreId\":%d}".formatted(genreId)));
	}

	private String userStatus() {
		return jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, user.id());
	}

	private int sessions(TestUser who) {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM user_sessions WHERE user_id = ?", Integer.class,
			who.id());
	}
}
