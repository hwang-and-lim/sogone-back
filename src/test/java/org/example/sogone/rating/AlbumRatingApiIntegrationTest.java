package org.example.sogone.rating;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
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
import org.example.sogone.external.appleMusic.CatalogAlbumDetail;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** 앨범 평가·리뷰·좋아요 (곡과 같은 구조) */
class AlbumRatingApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	private String albumId;
	private TestUser user;

	@BeforeEach
	void setUp() throws Exception {
		long seed = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		albumId = "AL" + seed;
		user = newUser();
		CatalogAlbum album = new CatalogAlbum(albumId, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null, null, 1,
			false, List.of("K-Pop"), null, null, null);
		given(appleMusicClient.getAlbum(albumId)).willReturn(Optional.of(
			new CatalogAlbumDetail(album, List.of(new CatalogArtist("AR" + seed, "가수", null, null)), List.of())));
	}

	@Test
	void DB에_없는_앨범을_평가하면_저장하고_album_stats와_사용자_앨범_평가_수가_늘어난다() throws Exception {
		rate(user, 7)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.created").value(true))
			.andExpect(jsonPath("$.data.trackRating.average").value(3.5))
			.andExpect(jsonPath("$.data.trackRating.count").value(1));
		rate(user, 9).andExpect(jsonPath("$.data.created").value(false)).andExpect(jsonPath("$.data.trackRating.average").value(4.5));

		Map<String, Object> stats = jdbcTemplate.queryForMap("""
			SELECT s.rating_count, s.rating_sum FROM album_stats s JOIN albums a ON a.id = s.album_id WHERE a.apple_id = ?
			""", albumId);
		assertThat(stats).containsEntry("rating_count", 1).containsEntry("rating_sum", 9L);
		assertThat(jdbcTemplate.queryForMap("SELECT rating_count, album_rating_count FROM user_stats WHERE user_id = ?", user.id()))
			.containsEntry("rating_count", 0)        // 곡 평가 수는 그대로
			.containsEntry("album_rating_count", 1);
	}

	@Test
	void 앨범_리뷰_쓰기_목록_좋아요() throws Exception {
		rate(user, 8);
		mockMvc.perform(put("/api/albums/{id}/rating/review", albumId).header(HttpHeaders.AUTHORIZATION, user.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"review\":\"처음부터 끝까지\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.review").value("처음부터 끝까지"));
		Long ratingId = jdbcTemplate.queryForObject("SELECT id FROM album_ratings WHERE user_id = ?", Long.class, user.id());

		TestUser liker = newUser();
		mockMvc.perform(put("/api/album-ratings/{id}/like", ratingId).header(HttpHeaders.AUTHORIZATION, liker.bearer()))
			.andExpect(jsonPath("$.data.likeCount").value(1));

		mockMvc.perform(get("/api/albums/{id}/reviews", albumId).header(HttpHeaders.AUTHORIZATION, liker.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[0].review").value("처음부터 끝까지"))
			.andExpect(jsonPath("$.data.content[0].likedByMe").value(true));
		mockMvc.perform(get("/api/albums/{id}", albumId).header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(jsonPath("$.data.rating.reviewCount").value(1))
			.andExpect(jsonPath("$.data.myRating.review").value("처음부터 끝까지"));
	}

	@Test
	void 앨범_별점을_지우면_리뷰_좋아요와_통계도_정리된다() throws Exception {
		rate(user, 8);
		mockMvc.perform(put("/api/albums/{id}/rating/review", albumId).header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"review\":\"리뷰\"}"));
		Long ratingId = jdbcTemplate.queryForObject("SELECT id FROM album_ratings WHERE user_id = ?", Long.class, user.id());
		mockMvc.perform(put("/api/album-ratings/{id}/like", ratingId).header(HttpHeaders.AUTHORIZATION, newUser().bearer()));

		mockMvc.perform(delete("/api/albums/{id}/rating", albumId).header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(status().isNoContent());
		mockMvc.perform(delete("/api/albums/{id}/rating", albumId).header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(status().isNotFound());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM review_likes WHERE album_rating_id = ?", Integer.class,
			ratingId)).isZero();
		assertThat(jdbcTemplate.queryForMap("""
			SELECT s.rating_count, s.review_count FROM album_stats s JOIN albums a ON a.id = s.album_id WHERE a.apple_id = ?
			""", albumId)).containsEntry("rating_count", 0).containsEntry("review_count", 0);
		assertThat(jdbcTemplate.queryForObject("SELECT album_rating_count FROM user_stats WHERE user_id = ?", Integer.class,
			user.id())).isZero();
	}

	@Test
	void Apple에_없는_앨범은_404() throws Exception {
		given(appleMusicClient.getAlbum("none")).willReturn(Optional.empty());
		mockMvc.perform(put("/api/albums/{id}/rating", "none").header(HttpHeaders.AUTHORIZATION, user.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"score\":5}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("ALBUM_NOT_FOUND"));
	}

	private ResultActions rate(TestUser who, int score) throws Exception {
		return mockMvc.perform(put("/api/albums/{id}/rating", albumId).header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"score\":" + score + "}"));
	}
}
