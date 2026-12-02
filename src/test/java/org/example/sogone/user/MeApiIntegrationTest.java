package org.example.sogone.user;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;

import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** 내 정보·프로필 수정·비밀번호 변경·알림 설정 (API 문서 2-1 ~ 2-5) */
class MeApiIntegrationTest extends IntegrationTestSupport {

	private TestUser me;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
	}

	@Test
	void 내_정보에_설정_통계_안_읽은_알림_수가_온다() throws Exception {
		jdbcTemplate.update("""
			INSERT INTO user_stats (user_id, rating_count, album_rating_count, review_count, follower_count, following_count)
			VALUES (?, 142, 12, 38, 21, 17)
			""", me.id());
		jdbcTemplate.update("INSERT INTO notifications (user_id, type) VALUES (?, 'FOLLOW'), (?, 'FOLLOW')", me.id(), me.id());
		jdbcTemplate.update("INSERT INTO notifications (user_id, type, read_at) VALUES (?, 'FOLLOW', now())", me.id());

		getMe(me)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.userId").value(me.id().intValue()))
			.andExpect(jsonPath("$.data.role").value("USER"))
			.andExpect(jsonPath("$.data.status").value("ACTIVE"))
			.andExpect(jsonPath("$.data.onboarded").value(false))
			.andExpect(jsonPath("$.data.email").value(me.email()))
			.andExpect(jsonPath("$.data.emailVerified").value(true))
			.andExpect(jsonPath("$.data.pushSettings.enabled").value(true))
			.andExpect(jsonPath("$.data.stats.ratingCount").value(142))
			.andExpect(jsonPath("$.data.stats.followingCount").value(17))
			.andExpect(jsonPath("$.data.unreadNotificationCount").value(2))
			.andExpect(jsonPath("$.data.createdAt").isNotEmpty());
	}

	@Test
	void 통계_행이_없으면_모두_0() throws Exception {
		getMe(me).andExpect(jsonPath("$.data.stats.ratingCount").value(0))
			.andExpect(jsonPath("$.data.unreadNotificationCount").value(0));
	}

	@Test
	void 프로필은_보낸_필드만_바꾸고_빈_문자열이면_비운다() throws Exception {
		String nickname = "새닉_" + UUID.randomUUID().toString().substring(0, 6);
		patch(me, "{\"nickname\":\"%s\",\"bio\":\"요즘은 시티팝\",\"profileImageUrl\":\"https://img/1.png\"}".formatted(nickname))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.nickname").value(nickname))
			.andExpect(jsonPath("$.data.bio").value("요즘은 시티팝"));

		patch(me, "{\"bio\":\"\"}")
			.andExpect(jsonPath("$.data.bio").doesNotExist())
			.andExpect(jsonPath("$.data.nickname").value(nickname))           // 보내지 않은 필드는 그대로
			.andExpect(jsonPath("$.data.profileImageUrl").value("https://img/1.png"));
	}

	@Test
	void 닉네임_규칙과_중복() throws Exception {
		for (String bad : new String[] {"a", "공백 닉네임", "특수!문자", "가".repeat(21)}) {
			patch(me, "{\"nickname\":\"%s\"}".formatted(bad)).andExpect(status().isBadRequest());
		}
		String taken = "쓰는중_" + UUID.randomUUID().toString().substring(0, 6);
		jdbcTemplate.update("UPDATE users SET nickname = ? WHERE id = ?", taken, newUser().id());
		patch(me, "{\"nickname\":\"%s\"}".formatted(taken))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("DUPLICATE_NICKNAME"));
		// 내 닉네임을 그대로 보내는 건 중복이 아니다
		String mine = "내닉_" + UUID.randomUUID().toString().substring(0, 6);
		jdbcTemplate.update("UPDATE users SET nickname = ? WHERE id = ?", mine, me.id());
		patch(me, "{\"nickname\":\"%s\"}".formatted(mine)).andExpect(status().isOk());
		patch(me, "{\"bio\":\"%s\"}".formatted("가".repeat(151))).andExpect(status().isBadRequest());
	}

	@Test
	void 비밀번호를_바꾸면_모든_세션이_지워지고_새_비밀번호로_로그인된다() throws Exception {
		changePassword(me, PASSWORD, "newPassword123!").andExpect(status().isNoContent());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM user_sessions WHERE user_id = ?", Integer.class, me.id()))
			.isZero();
		login(me.email(), "newPassword123!", "IOS").andExpect(status().isOk());
		login(me.email(), PASSWORD, "IOS").andExpect(status().isUnauthorized());
	}

	@Test
	void 기존_비밀번호_재설정_API도_새_비밀번호가_저장된다() throws Exception {
		// 회귀 테스트: 세션 삭제 쿼리가 비밀번호 변경을 반영하기 전에 영속성 컨텍스트를 비워 변경이 사라지던 문제
		mockMvc.perform(put("/api/auth/password/reset").header(HttpHeaders.AUTHORIZATION, me.bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"%s\",\"newPassword\":\"resetPassword123!\"}".formatted(PASSWORD)))
			.andExpect(status().isOk());

		login(me.email(), "resetPassword123!", "IOS").andExpect(status().isOk());
	}

	@Test
	void 현재_비밀번호가_틀리면_401_소셜만_있으면_400_NO_PASSWORD() throws Exception {
		changePassword(me, "wrong-password", "newPassword123!")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("INVALID_CREDENTIALS"));

		jdbcTemplate.update("UPDATE user_auth_providers SET provider = 'KAKAO', password_hash = NULL WHERE user_id = ?", me.id());
		changePassword(me, PASSWORD, "newPassword123!")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("NO_PASSWORD"));
	}

	@Test
	void 알림_설정을_저장한다() throws Exception {
		mockMvc.perform(put("/api/me/push-settings").header(HttpHeaders.AUTHORIZATION, me.bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"enabled\":true,\"like\":true,\"comment\":false,\"follow\":true}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.comment").value(false));

		getMe(me).andExpect(jsonPath("$.data.pushSettings.comment").value(false))
			.andExpect(jsonPath("$.data.pushSettings.like").value(true));
		mockMvc.perform(put("/api/me/push-settings").header(HttpHeaders.AUTHORIZATION, me.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
			.andExpect(status().isBadRequest());
	}

	private ResultActions getMe(TestUser who) throws Exception {
		return mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private ResultActions patch(TestUser who, String body) throws Exception {
		return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/me")
			.header(HttpHeaders.AUTHORIZATION, who.bearer()).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions changePassword(TestUser who, String current, String next) throws Exception {
		return mockMvc.perform(put("/api/me/password").header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, next)));
	}
}
