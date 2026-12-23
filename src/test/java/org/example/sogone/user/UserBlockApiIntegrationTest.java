package org.example.sogone.user;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** 차단·해제·차단 목록 (API 문서 4-7, 2-6) */
class UserBlockApiIntegrationTest extends IntegrationTestSupport {

	private TestUser me;
	private TestUser other;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
		other = newUser();
	}

	@Test
	void 차단하면_양쪽_팔로우와_팔로워_수가_정리된다() throws Exception {
		send(put("/api/users/{id}/follow", other.id()), me);
		send(put("/api/users/{id}/follow", me.id()), other);

		send(put("/api/users/{id}/block", other.id()), me).andExpect(status().isNoContent());

		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(*) FROM user_follows WHERE follower_id IN (?, ?) AND followee_id IN (?, ?)", Integer.class,
			me.id(), other.id(), me.id(), other.id())).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT follower_count + following_count FROM user_stats WHERE user_id = ?",
			Integer.class, me.id())).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT follower_count + following_count FROM user_stats WHERE user_id = ?",
			Integer.class, other.id())).isZero();
		// 차단 후에는 팔로우할 수 없고, 상대도 나를 팔로우할 수 없다
		send(put("/api/users/{id}/follow", other.id()), me).andExpect(status().isForbidden());
		send(put("/api/users/{id}/follow", me.id()), other).andExpect(status().isForbidden());
	}

	@Test
	void 차단은_여러_번_해도_204이고_해제하면_목록에서_빠진다() throws Exception {
		send(put("/api/users/{id}/block", other.id()), me).andExpect(status().isNoContent());
		send(put("/api/users/{id}/block", other.id()), me).andExpect(status().isNoContent());

		send(get("/api/me/blocks"), me)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[*].userId").value(contains(other.id().intValue())))
			.andExpect(jsonPath("$.data.content[0].blockedAt").isNotEmpty());
		send(get("/api/users/{id}", other.id()), me).andExpect(jsonPath("$.data.isBlocked").value(true));

		send(delete("/api/users/{id}/block", other.id()), me).andExpect(status().isNoContent());
		send(delete("/api/users/{id}/block", other.id()), me).andExpect(status().isNoContent());
		send(get("/api/me/blocks"), me).andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 자기_자신은_차단할_수_없다() throws Exception {
		send(put("/api/users/{id}/block", me.id()), me)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("CANNOT_BLOCK_SELF"));
	}

	@Test
	void 차단_관계인_사용자는_팔로워_목록과_사용자_검색에서_빠진다() throws Exception {
		TestUser star = newUser();
		send(put("/api/users/{id}/follow", star.id()), other);
		send(put("/api/users/{id}/follow", star.id()), newUser());
		send(put("/api/users/{id}/block", me.id()), other);   // 상대가 나를 차단해도 빠진다

		send(get("/api/users/{id}/followers", star.id()), me)
			.andExpect(jsonPath("$.data.totalElements").value(1))
			.andExpect(jsonPath("$.data.content[*].userId", not(hasItem(other.id().intValue()))));
		String nickname = jdbcTemplate.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, other.id());
		send(get("/api/search").param("q", nickname).param("type", "USER"), me)
			.andExpect(jsonPath("$.data.content[*].userId", not(hasItem(other.id().intValue()))));
	}

	private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
		TestUser who) throws Exception {
		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}
}
