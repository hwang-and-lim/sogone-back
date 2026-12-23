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

/** 사용자 프로필·팔로우·팔로워 목록 (API 문서 4-1, 4-5, 4-6) */
class UserProfileFollowApiIntegrationTest extends IntegrationTestSupport {

	private TestUser me;
	private TestUser other;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
		other = newUser();
	}

	@Test
	void 프로필은_공개이고_통계와_적중률을_준다() throws Exception {
		jdbcTemplate.update("""
			INSERT INTO user_stats (user_id, rating_count, review_count, recommended_track_count, hit_rating_count, hit_rating_sum)
			VALUES (?, 812, 230, 64, 10, 82)
			""", other.id());

		mockMvc.perform(get("/api/users/{id}", other.id()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.userId").value(other.id().intValue()))
			.andExpect(jsonPath("$.data.stats.ratingCount").value(812))
			.andExpect(jsonPath("$.data.stats.recommendedTrackCount").value(64))
			.andExpect(jsonPath("$.data.stats.hitRate").value(4.1))
			.andExpect(jsonPath("$.data.isFollowing").value(false))
			.andExpect(jsonPath("$.data.isMe").value(false));
		profile(other, other).andExpect(jsonPath("$.data.isMe").value(true));
	}

	@Test
	void 적중률은_평가가_5개_미만이면_null() throws Exception {
		jdbcTemplate.update("INSERT INTO user_stats (user_id, hit_rating_count, hit_rating_sum) VALUES (?, 4, 40)", other.id());
		mockMvc.perform(get("/api/users/{id}", other.id())).andExpect(jsonPath("$.data.stats.hitRate").value(nullValue()));
	}

	@Test
	void 탈퇴했거나_나를_차단한_사용자의_프로필은_404() throws Exception {
		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", other.id(), me.id());
		profile(me, other).andExpect(status().isNotFound()).andExpect(jsonPath("$.data.code").value("USER_NOT_FOUND"));
		mockMvc.perform(get("/api/users/{id}", other.id())).andExpect(status().isOk());   // 비로그인은 볼 수 있다

		jdbcTemplate.update("UPDATE users SET status = 'DELETED', deleted_at = now() WHERE id = ?", other.id());
		mockMvc.perform(get("/api/users/{id}", other.id())).andExpect(status().isNotFound());
	}

	@Test
	void 팔로우하면_두_사람의_통계가_바뀌고_여러_번_해도_한_번만_센다() throws Exception {
		follow(me, other).andExpect(status().isNoContent());
		follow(me, other).andExpect(status().isNoContent());

		assertThat(stat(other, "follower_count")).isEqualTo(1);
		assertThat(stat(me, "following_count")).isEqualTo(1);
		profile(me, other).andExpect(jsonPath("$.data.isFollowing").value(true))
			.andExpect(jsonPath("$.data.stats.followerCount").value(1));

		unfollow(me, other).andExpect(status().isNoContent());
		unfollow(me, other).andExpect(status().isNoContent());
		assertThat(stat(other, "follower_count")).isZero();
		assertThat(stat(me, "following_count")).isZero();
	}

	@Test
	void 자기_자신은_400_차단_관계면_403_없는_사용자는_404() throws Exception {
		follow(me, me).andExpect(status().isBadRequest()).andExpect(jsonPath("$.data.code").value("CANNOT_FOLLOW_SELF"));

		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", other.id(), me.id());
		follow(me, other).andExpect(status().isForbidden()).andExpect(jsonPath("$.data.code").value("BLOCKED_USER"));

		mockMvc.perform(put("/api/users/{id}/follow", 999_999_999L).header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isNotFound());
		mockMvc.perform(put("/api/users/{id}/follow", other.id())).andExpect(status().isUnauthorized());
	}

	@Test
	void 팔로워_팔로잉_목록은_최근_순이고_내_팔로우_여부를_준다() throws Exception {
		TestUser a = newUser();
		TestUser b = newUser();
		follow(a, other);
		follow(b, other);
		follow(me, a);
		jdbcTemplate.update("UPDATE user_follows SET created_at = now() - interval '1 hour' WHERE follower_id = ?", a.id());

		mockMvc.perform(get("/api/users/{id}/followers", other.id()).header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[*].userId").value(contains(b.id().intValue(), a.id().intValue())))
			.andExpect(jsonPath("$.data.content[0].isFollowing").value(false))
			.andExpect(jsonPath("$.data.content[1].isFollowing").value(true))
			.andExpect(jsonPath("$.data.totalElements").value(2));
		mockMvc.perform(get("/api/users/{id}/following", a.id()))
			.andExpect(jsonPath("$.data.content[*].userId").value(contains(other.id().intValue())));
	}

	private ResultActions profile(TestUser viewer, TestUser target) throws Exception {
		return mockMvc.perform(get("/api/users/{id}", target.id()).header(HttpHeaders.AUTHORIZATION, viewer.bearer()));
	}

	private ResultActions follow(TestUser who, TestUser target) throws Exception {
		return mockMvc.perform(put("/api/users/{id}/follow", target.id()).header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private ResultActions unfollow(TestUser who, TestUser target) throws Exception {
		return mockMvc.perform(delete("/api/users/{id}/follow", target.id()).header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private int stat(TestUser who, String column) {
		return jdbcTemplate.queryForObject("SELECT " + column + " FROM user_stats WHERE user_id = ?", Integer.class, who.id());
	}
}
