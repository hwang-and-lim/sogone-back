package org.example.sogone.rating;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 곡 별점 API (PUT/DELETE /api/tracks/{appleId}/rating) 통합 테스트.
 * 평가 저장과 통계(track_stats·artist_stats·user_stats·track_weekly_stats) 갱신을 함께 확인한다.
 */
class TrackRatingApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	private String trackId;
	private String artistId;
	private TestUser user;

	@BeforeEach
	void setUp() throws Exception {
		long seed = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		trackId = "T" + seed;
		artistId = "AR" + seed;
		user = newUser();
		given(appleMusicClient.getTrack(trackId)).willReturn(Optional.of(catalogTrack(seed)));
	}

	@Test
	void DB에_없는_곡을_평가하면_먼저_저장하고_평가한다() throws Exception {
		rate(user, 9, "TRACK_PAGE")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.ratingId").isNumber())
			.andExpect(jsonPath("$.data.score").value(9))
			.andExpect(jsonPath("$.data.review").value(nullValue()))
			.andExpect(jsonPath("$.data.isPublic").value(true))
			.andExpect(jsonPath("$.data.trackRating.average").value(4.5))
			.andExpect(jsonPath("$.data.trackRating.count").value(1))
			.andExpect(jsonPath("$.data.created").value(true));

		assertThat(jdbcTemplate.queryForObject(
			"SELECT source FROM track_ratings r JOIN tracks t ON t.id = r.track_id WHERE t.apple_id = ?",
			String.class, trackId)).isEqualTo("TRACK_PAGE");
	}

	@Test
	void 별점을_바꾸면_created_false이고_통계가_새_별점으로_바뀐다() throws Exception {
		rate(user, 9, "TRACK_PAGE").andExpect(status().isOk());

		rate(user, 4, "COMMUNITY")
			.andExpect(jsonPath("$.data.created").value(false))
			.andExpect(jsonPath("$.data.score").value(4))
			.andExpect(jsonPath("$.data.trackRating.average").value(2.0));

		Map<String, Object> stats = trackStats();
		assertThat(stats.get("rating_count")).isEqualTo(1);
		assertThat(stats.get("rating_sum")).isEqualTo(4L);
		assertThat(hist()).containsExactly(0, 0, 0, 1, 0, 0, 0, 0, 0, 0);
		// source는 처음 평가할 때만 저장
		assertThat(jdbcTemplate.queryForObject(
			"SELECT source FROM track_ratings r JOIN tracks t ON t.id = r.track_id WHERE t.apple_id = ?",
			String.class, trackId)).isEqualTo("TRACK_PAGE");
	}

	@Test
	void 여러_사용자의_평가가_평균_개수_히스토그램에_쌓인다() throws Exception {
		rate(user, 10, null).andExpect(status().isOk());
		rate(newUser(), 6, null).andExpect(status().isOk());
		rate(newUser(), 6, null)
			.andExpect(jsonPath("$.data.trackRating.average").value(3.7))   // (10+6+6)/3/2 = 3.67
			.andExpect(jsonPath("$.data.trackRating.count").value(3));

		assertThat(hist()).containsExactly(0, 0, 0, 0, 0, 2, 0, 0, 0, 1);
	}

	@Test
	void 아티스트_사용자_주간_통계도_함께_갱신된다() throws Exception {
		rate(user, 8, null).andExpect(status().isOk());
		rate(newUser(), 6, null).andExpect(status().isOk());

		Map<String, Object> artist = jdbcTemplate.queryForMap("""
			SELECT s.rating_count, s.rating_sum FROM artist_stats s JOIN artists a ON a.id = s.artist_id WHERE a.apple_id = ?
			""", artistId);
		assertThat(artist.get("rating_count")).isEqualTo(2);
		assertThat(artist.get("rating_sum")).isEqualTo(14L);

		Map<String, Object> userStats = jdbcTemplate.queryForMap(
			"SELECT rating_count, rating_sum FROM user_stats WHERE user_id = ?", user.id());
		assertThat(userStats.get("rating_count")).isEqualTo(1);
		assertThat(userStats.get("rating_sum")).isEqualTo(8L);

		Map<String, Object> weekly = jdbcTemplate.queryForMap("""
			SELECT w.rating_count, w.rating_sum FROM track_weekly_stats w JOIN tracks t ON t.id = w.track_id
			WHERE t.apple_id = ? AND w.week_start = date_trunc('week', now())::date
			""", trackId);
		assertThat(weekly.get("rating_count")).isEqualTo(2);
		assertThat(weekly.get("rating_sum")).isEqualTo(14L);
	}

	@Test
	void 들어볼래요에_담긴_곡을_평가하면_rated_at을_남긴다() throws Exception {
		rate(user, 7, null).andExpect(status().isOk());   // 곡 저장
		jdbcTemplate.update("DELETE FROM track_ratings WHERE user_id = ?", user.id());
		jdbcTemplate.update("""
			INSERT INTO wishlist_items (user_id, track_id) SELECT ?, id FROM tracks WHERE apple_id = ?
			""", user.id(), trackId);

		rate(user, 7, null).andExpect(status().isOk());

		assertThat(jdbcTemplate.queryForObject(
			"SELECT rated_at IS NOT NULL FROM wishlist_items WHERE user_id = ?", Boolean.class, user.id())).isTrue();
	}

	@Test
	void 별점을_지우면_리뷰_좋아요_태그도_지우고_통계를_되돌린다() throws Exception {
		rate(user, 9, null).andExpect(status().isOk());
		Long ratingId = jdbcTemplate.queryForObject("SELECT id FROM track_ratings WHERE user_id = ?", Long.class, user.id());
		TestUser liker = newUser();
		jdbcTemplate.update("INSERT INTO review_likes (user_id, track_rating_id) VALUES (?, ?)", liker.id(), ratingId);
		Long tagId = jdbcTemplate.queryForObject(
			"INSERT INTO tags (name) VALUES (?) RETURNING id", Long.class, "tag-" + trackId);
		jdbcTemplate.update("""
			INSERT INTO track_tags (user_id, track_id, tag_id) SELECT ?, id, ? FROM tracks WHERE apple_id = ?
			""", user.id(), tagId, trackId);

		delete(user).andExpect(status().isNoContent());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM track_ratings WHERE user_id = ?", Integer.class, user.id())).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM review_likes WHERE track_rating_id = ?", Integer.class, ratingId)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM track_tags WHERE user_id = ?", Integer.class, user.id())).isZero();
		assertThat(trackStats().get("rating_count")).isEqualTo(0);
		assertThat(hist()).containsOnly(0);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM tracks WHERE apple_id = ?", Integer.class, trackId))
			.isEqualTo(1);   // 곡은 남는다
	}

	@Test
	void 평가가_없는데_지우면_404() throws Exception {
		delete(user)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("RATING_NOT_FOUND"));
		rate(user, 5, null).andExpect(status().isOk());
		delete(user).andExpect(status().isNoContent());
		delete(user).andExpect(status().isNotFound());
	}

	@Test
	void 별점은_1부터_10까지이고_source는_정해진_값만() throws Exception {
		for (String body : List.of("{}", "{\"score\":0}", "{\"score\":11}", "{\"score\":5,\"source\":\"WRONG\"}")) {
			mockMvc.perform(put("/api/tracks/{id}/rating", trackId).header(HttpHeaders.AUTHORIZATION, user.bearer())
					.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.code").value("INVALID_INPUT"));
		}
	}

	@Test
	void 로그인하지_않으면_401_Apple에_없는_곡이면_404() throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/rating", trackId).contentType(MediaType.APPLICATION_JSON).content("{\"score\":5}"))
			.andExpect(status().isUnauthorized());
		given(appleMusicClient.getTrack("none")).willReturn(Optional.empty());
		mockMvc.perform(put("/api/tracks/{id}/rating", "none").header(HttpHeaders.AUTHORIZATION, user.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"score\":5}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("TRACK_NOT_FOUND"));
	}

	@Test
	void 평가하면_곡_상세의_별점과_내_별점에_반영된다() throws Exception {
		rate(user, 8, null).andExpect(status().isOk());

		mockMvc.perform(get("/api/tracks/{id}", trackId).header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(jsonPath("$.data.rating.average").value(4.0))
			.andExpect(jsonPath("$.data.rating.histogram[7]").value(1))
			.andExpect(jsonPath("$.data.myRating.score").value(8));
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions rate(TestUser who, int score, String source) throws Exception {
		String body = source == null ? "{\"score\":%d}".formatted(score)
			: "{\"score\":%d,\"source\":\"%s\"}".formatted(score, source);
		return mockMvc.perform(put("/api/tracks/{id}/rating", trackId).header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions delete(TestUser who) throws Exception {
		return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
			.delete("/api/tracks/{id}/rating", trackId).header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private Map<String, Object> trackStats() {
		return jdbcTemplate.queryForMap("""
			SELECT s.rating_count, s.rating_sum FROM track_stats s JOIN tracks t ON t.id = s.track_id WHERE t.apple_id = ?
			""", trackId);
	}

	private List<Integer> hist() {
		Integer[] hist = jdbcTemplate.queryForObject("""
			SELECT s.rating_hist FROM track_stats s JOIN tracks t ON t.id = s.track_id WHERE t.apple_id = ?
			""", (rs, n) -> (Integer[])rs.getArray(1).getArray(), trackId);
		return List.of(hist);
	}

	private CatalogTrack catalogTrack(long seed) {
		CatalogAlbum album = new CatalogAlbum("AL" + seed, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null, null, 1,
			true, List.of("K-Pop"), null, null, null);
		return new CatalogTrack(trackId, null, "곡", "가수", "앨범", 180_000L, LocalDate.of(2025, 1, 1), null, null, 1, 1,
			List.of("K-Pop"), null, null, null, null, true, album, List.of(new CatalogArtist(artistId, "가수", null, null)));
	}
}
