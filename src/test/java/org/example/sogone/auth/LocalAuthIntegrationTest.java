package org.example.sogone.auth;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class LocalAuthIntegrationTest extends IntegrationTestSupport {

	@Test
	void 회원가입하면_토큰이_발급된다() throws Exception {
		signup(uniqueEmail(), "IOS")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.accessToken").isNotEmpty())
			.andExpect(jsonPath("$.data.refreshToken").isNotEmpty());
	}

	@Test
	void 이미_가입한_이메일이면_409() throws Exception {
		String email = uniqueEmail();
		signup(email, "IOS");

		signup(email, "IOS")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("DUPLICATE_EMAIL"));
	}

	@Test
	void 비밀번호가_틀리면_401() throws Exception {
		String email = uniqueEmail();
		signup(email, "IOS");

		login(email, "wrong-password", "IOS")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("INVALID_CREDENTIALS"));
	}

	@Test
	void 한_IP에서_5회_틀려도_다른_IP에서는_로그인된다() throws Exception {
		String email = uniqueEmail();
		signup(email, "IOS");
		for (int i = 0; i < 5; i++) {
			loginFrom("203.0.113.1", email, "wrong-password").andExpect(status().isUnauthorized());
		}

		loginFrom("203.0.113.1", email, PASSWORD).andExpect(jsonPath("$.data.code").value("ACCOUNT_LOCKED"));
		loginFrom("203.0.113.2", email, PASSWORD).andExpect(status().isOk());
	}

	@Test
	void 로그인에_성공하면_틀린_횟수가_초기화된다() throws Exception {
		String email = uniqueEmail();
		signup(email, "IOS");
		for (int round = 0; round < 2; round++) {
			for (int i = 0; i < 4; i++) {
				login(email, "wrong-password", "IOS");
			}
			login(email, PASSWORD, "IOS").andExpect(status().isOk());
		}
	}

	@Test
	void 비밀번호_변경에서_현재_비밀번호를_5회_틀리면_막힌다() throws Exception {
		TestUser user = newUser();
		for (int i = 0; i < 5; i++) {
			changePassword(user, "/api/me/password", "wrong-password")
				.andExpect(jsonPath("$.data.code").value("INVALID_CREDENTIALS"));
		}

		changePassword(user, "/api/me/password", PASSWORD)
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("ACCOUNT_LOCKED"));
		changePassword(user, "/api/auth/password/reset", PASSWORD)
			.andExpect(jsonPath("$.data.code").value("ACCOUNT_LOCKED"));
	}

	private ResultActions loginFrom(String ip, String email, String password) throws Exception {
		return mockMvc.perform(post("/api/auth/login").header("CF-Connecting-IP", ip)
			.contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"%s","password":"%s","platform":"IOS"}
				""".formatted(email, password)));
	}

	private ResultActions changePassword(TestUser user, String path, String currentPassword) throws Exception {
		return mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("""
				{"currentPassword":"%s","newPassword":"new-password-1"}
				""".formatted(currentPassword)));
	}

	@Test
	void 로그인_5회_실패하면_올바른_비밀번호도_잠금() throws Exception {
		String email = uniqueEmail();
		signup(email, "IOS");
		for (int i = 0; i < 5; i++) {
			login(email, "wrong-password", "IOS");
		}

		login(email, PASSWORD, "IOS")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("ACCOUNT_LOCKED"));
	}

	@Test
	void 웹은_Refresh_Token을_HttpOnly_쿠키로만_준다() throws Exception {
		String email = uniqueEmail();
		signup(email, "IOS");

		login(email, PASSWORD, "WEB")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.accessToken").isNotEmpty())
			.andExpect(jsonPath("$.data.refreshToken").doesNotExist())
			.andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("HttpOnly")));
	}

	@Test
	void 재발급하면_이전_Refresh_Token은_사용할_수_없다() throws Exception {
		String oldToken = data(signup(uniqueEmail(), "IOS")).path("refreshToken").asString();

		reissue(oldToken).andExpect(status().isOk());

		reissue(oldToken)
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("INVALID_REFRESH_TOKEN"));
	}

	@Test
	void 로그아웃한_Refresh_Token으로는_재발급할_수_없다() throws Exception {
		String token = data(signup(uniqueEmail(), "IOS")).path("refreshToken").asString();

		postJson("/api/auth/logout", refreshTokenBody(token)).andExpect(status().isOk());

		reissue(token).andExpect(status().isUnauthorized());
	}

	@Test
	void 같은_플랫폼으로_다시_로그인하면_이전_세션은_삭제된다() throws Exception {
		String email = uniqueEmail();
		String first = data(signup(email, "IOS")).path("refreshToken").asString();

		login(email, PASSWORD, "IOS").andExpect(status().isOk());

		reissue(first).andExpect(status().isUnauthorized());
		Long sessions = jdbcTemplate.queryForObject("""
			select count(*) from user_sessions s
			join user_auth_providers p on p.user_id = s.user_id
			where p.provider_user_id = ? and s.platform = 'IOS'
			""", Long.class, email);
		assertThat(sessions).isEqualTo(1);
	}

	private org.springframework.test.web.servlet.ResultActions reissue(String refreshToken) throws Exception {
		return postJson("/api/auth/reissue", refreshTokenBody(refreshToken));
	}

	private String refreshTokenBody(String refreshToken) {
		return """
			{"refreshToken":"%s"}
			""".formatted(refreshToken);
	}
}
