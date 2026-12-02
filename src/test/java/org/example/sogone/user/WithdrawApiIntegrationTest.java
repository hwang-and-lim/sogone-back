package org.example.sogone.user;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Map;

import org.example.sogone.support.IntegrationTestSupport;
import org.example.sogone.user.service.AppleAccountUnlinker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

/** 탈퇴 (DELETE /api/me, API 문서 2-7) */
class WithdrawApiIntegrationTest extends IntegrationTestSupport {

	@MockitoSpyBean
	AppleAccountUnlinker appleAccountUnlinker;

	private TestUser me;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
	}

	@Test
	void 탈퇴하면_상태_닉네임_세션_로그인_수단이_정리된다() throws Exception {
		jdbcTemplate.update("UPDATE users SET bio = '소개', profile_image_url = 'https://img' WHERE id = ?", me.id());

		withdraw(me, "{\"password\":\"%s\",\"reason\":\"잘 안 써요\"}".formatted(PASSWORD)).andExpect(status().isNoContent());

		Map<String, Object> user = jdbcTemplate.queryForMap(
			"SELECT status, nickname, bio, profile_image_url, deleted_at FROM users WHERE id = ?", me.id());
		assertThat(user.get("status")).isEqualTo("DELETED");
		assertThat(user.get("nickname")).isEqualTo("탈퇴한 사용자_" + me.id());
		assertThat(user.get("bio")).isNull();
		assertThat(user.get("profile_image_url")).isNull();
		assertThat(user.get("deleted_at")).isNotNull();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM user_sessions WHERE user_id = ?", Integer.class, me.id()))
			.isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM user_auth_providers WHERE user_id = ? AND email IS NOT NULL",
			Integer.class, me.id())).isZero();
	}

	@Test
	void 탈퇴하면_로그인할_수_없고_같은_이메일로_다시_가입할_수_있다() throws Exception {
		withdraw(me, "{\"password\":\"%s\"}".formatted(PASSWORD)).andExpect(status().isNoContent());

		login(me.email(), PASSWORD, "IOS").andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, me.bearer())).andExpect(status().isNotFound());

		signup(me.email(), "IOS").andExpect(status().isCreated());
		Long newId = jdbcTemplate.queryForObject(
			"SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, me.email());
		assertThat(newId).isNotEqualTo(me.id());   // 새 사용자로 가입
	}

	@Test
	void 별점은_남고_작성자가_탈퇴한_사용자로_보인다() throws Exception {
		Long trackId = jdbcTemplate.queryForObject("""
			WITH g AS (SELECT id FROM genres WHERE slug = 'etc'),
			     al AS (INSERT INTO albums (primary_genre_id, apple_id, title, artist_display_name, synced_at)
			            SELECT id, 'WAL' || ?, '앨범', '가수', now() FROM g RETURNING id)
			INSERT INTO tracks (album_id, apple_id, title, artist_display_name, synced_at)
			SELECT id, 'WT' || ?, '곡', '가수', now() FROM al RETURNING id
			""", Long.class, me.id(), me.id());
		jdbcTemplate.update("INSERT INTO track_ratings (user_id, track_id, score, review) VALUES (?, ?, 8, '리뷰')",
			me.id(), trackId);

		withdraw(me, "{\"password\":\"%s\"}".formatted(PASSWORD)).andExpect(status().isNoContent());

		mockMvc.perform(get("/api/tracks/{id}/reviews", "WT" + me.id()))
			.andExpect(jsonPath("$.data.content[0].review").value("리뷰"))
			.andExpect(jsonPath("$.data.content[0].user.nickname").value("탈퇴한 사용자_" + me.id()));
	}

	@Test
	void 비밀번호가_없거나_틀리면_탈퇴하지_않는다() throws Exception {
		withdraw(me, "{}").andExpect(status().isBadRequest());
		withdraw(me, "{\"password\":\"wrong-password\"}")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("INVALID_CREDENTIALS"));

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, me.id()))
			.isEqualTo("ACTIVE");
	}

	@Test
	void 소셜만_있으면_비밀번호_없이_탈퇴하고_애플이면_연결_해제를_시도한다() throws Exception {
		jdbcTemplate.update("""
			UPDATE user_auth_providers SET provider = 'APPLE', provider_user_id = 'apple-' || user_id, password_hash = NULL
			WHERE user_id = ?
			""", me.id());

		withdraw(me, null).andExpect(status().isNoContent());

		verify(appleAccountUnlinker).unlink(me.id());
		assertThat(jdbcTemplate.queryForObject("SELECT provider_user_id FROM user_auth_providers WHERE user_id = ?",
			String.class, me.id())).startsWith("withdrawn:");
	}

	@Test
	void 이메일_가입자는_애플_연결_해제를_부르지_않는다() throws Exception {
		withdraw(me, "{\"password\":\"%s\"}".formatted(PASSWORD)).andExpect(status().isNoContent());
		verify(appleAccountUnlinker, never()).unlink(anyLong());
	}

	private ResultActions withdraw(TestUser who, String body) throws Exception {
		var request = delete("/api/me").header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mockMvc.perform(request);
	}
}
