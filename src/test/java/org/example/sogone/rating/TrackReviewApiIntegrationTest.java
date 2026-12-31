package org.example.sogone.rating;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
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
 * 곡 리뷰 API (6-3 ~ 6-6): 쓰기·고치기·삭제·목록·좋아요.
 */
class TrackReviewApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	private String trackId;
	private TestUser writer;

	@BeforeEach
	void setUp() throws Exception {
		long seed = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		trackId = "T" + seed;
		writer = newUser();
		CatalogAlbum album = new CatalogAlbum("AL" + seed, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null, null, 1,
			true, List.of("K-Pop"), null, null, null);
		given(appleMusicClient.getTrack(trackId)).willReturn(Optional.of(new CatalogTrack(trackId, null, "곡", "가수",
			"앨범", 1L, LocalDate.of(2025, 1, 1), null, null, 1, 1, List.of("K-Pop"), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + seed, "가수", null, null)))));
	}

	/* ========================= 쓰기·고치기·삭제 ========================= */

	@Test
	void 별점을_남긴_뒤_리뷰를_쓰면_리뷰_수가_늘어난다() throws Exception {
		rate(writer, 9);

		review(writer, "  해 질 녘에 딱  ", null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.review").value("해 질 녘에 딱"))   // 앞뒤 공백 제거
			.andExpect(jsonPath("$.data.isPublic").value(true))
			.andExpect(jsonPath("$.data.score").value(9))
			.andExpect(jsonPath("$.data.created").value(false));
		review(writer, "고친 리뷰", false).andExpect(jsonPath("$.data.isPublic").value(false));

		assertThat(trackReviewCount()).isEqualTo(1);   // 고쳐도 한 번만 센다
		assertThat(jdbcTemplate.queryForObject("SELECT review_count FROM user_stats WHERE user_id = ?", Integer.class,
			writer.id())).isEqualTo(1);
	}

	@Test
	void 별점_없이_리뷰를_쓰면_404_RATING_NOT_FOUND() throws Exception {
		review(writer, "리뷰", null)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("RATING_NOT_FOUND"));
	}

	@Test
	void 리뷰는_1자에서_1000자() throws Exception {
		rate(writer, 9);
		review(writer, "   ", null).andExpect(status().isBadRequest());
		review(writer, "가".repeat(1001), null).andExpect(status().isBadRequest());
		review(writer, "가".repeat(1000), null).andExpect(status().isOk());
	}

	@Test
	void 운영자가_지운_리뷰는_다시_쓸_수_없다() throws Exception {
		rate(writer, 9);
		review(writer, "리뷰", null);
		jdbcTemplate.update("UPDATE track_ratings SET review_status = 'REMOVED' WHERE user_id = ?", writer.id());

		review(writer, "다시", null)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.data.code").value("REVIEW_REMOVED"));
	}

	@Test
	void 이용_제한_중이면_403_USER_RESTRICTED와_제한_종료_시각() throws Exception {
		rate(writer, 9);
		jdbcTemplate.update("UPDATE users SET status = 'RESTRICTED', restricted_until = now() + interval '3 days' WHERE id = ?",
			writer.id());

		review(writer, "리뷰", null)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.data.code").value("USER_RESTRICTED"))
			.andExpect(jsonPath("$.data.restrictedUntil").isNotEmpty());
	}

	@Test
	void 리뷰만_지우면_별점은_남고_좋아요도_지워진다() throws Exception {
		rate(writer, 9);
		review(writer, "리뷰", null);
		Long ratingId = ratingId(writer);
		TestUser liker = newUser();
		like(liker, ratingId).andExpect(jsonPath("$.data.likeCount").value(1));

		mockMvc.perform(delete("/api/tracks/{id}/rating/review", trackId).header(HttpHeaders.AUTHORIZATION, writer.bearer()))
			.andExpect(status().isNoContent());

		assertThat(jdbcTemplate.queryForMap("SELECT score, review, like_count FROM track_ratings WHERE id = ?", ratingId))
			.containsEntry("score", 9).containsEntry("review", null).containsEntry("like_count", 0);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM review_likes WHERE track_rating_id = ?", Integer.class,
			ratingId)).isZero();
		assertThat(trackReviewCount()).isZero();
	}

	/* ========================= 목록 ========================= */

	@Test
	void 리뷰_목록은_공개_정상_리뷰만_인기순으로_보여_주고_차단한_사용자는_뺀다() throws Exception {
		TestUser popular = newUser();
		TestUser privateOne = newUser();
		TestUser blocked = newUser();
		TestUser noReview = newUser();
		TestUser viewer = newUser();
		for (TestUser u : List.of(writer, popular, privateOne, blocked, noReview)) {
			rate(u, 8);
		}
		review(writer, "최신 리뷰", null);
		review(popular, "좋아요 많은 리뷰", null);
		review(privateOne, "나만 보기", false);
		review(blocked, "차단된 사람 리뷰", null);
		like(viewer, ratingId(popular));
		like(writer, ratingId(popular));
		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", viewer.id(), blocked.id());

		reviews(viewer, "POPULAR")
			.andExpect(jsonPath("$.data.content[*].review").value(contains("좋아요 많은 리뷰", "최신 리뷰")))
			.andExpect(jsonPath("$.data.content[0].likeCount").value(2))
			.andExpect(jsonPath("$.data.content[0].likedByMe").value(true))
			.andExpect(jsonPath("$.data.content[0].user.userId").value(popular.id().intValue()))
			.andExpect(jsonPath("$.data.content[0].score").value(8))
			.andExpect(jsonPath("$.data.content[0].updatedAt").isNotEmpty())
			.andExpect(jsonPath("$.data.totalElements").value(2));
		// 비로그인은 차단 조건이 없어 3개, likedByMe는 false
		reviews(null, "LATEST")
			.andExpect(jsonPath("$.data.totalElements").value(3))
			.andExpect(jsonPath("$.data.content[*].likedByMe", everyItem(is(false))));
	}

	@Test
	void DB에_없는_곡의_리뷰_목록은_빈_페이지() throws Exception {
		mockMvc.perform(get("/api/tracks/{id}/reviews", "unknown-" + trackId))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content").isEmpty())
			.andExpect(jsonPath("$.data.totalElements").value(0));
	}

	/* ========================= 좋아요 ========================= */

	@Test
	void 좋아요는_여러_번_눌러도_한_번만_세고_취소도_마찬가지() throws Exception {
		rate(writer, 9);
		review(writer, "리뷰", null);
		Long ratingId = ratingId(writer);
		TestUser liker = newUser();

		like(liker, ratingId).andExpect(jsonPath("$.data.likeCount").value(1)).andExpect(jsonPath("$.data.liked").value(true));
		like(liker, ratingId).andExpect(status().isOk()).andExpect(jsonPath("$.data.likeCount").value(1));
		unlike(liker, ratingId).andExpect(jsonPath("$.data.likeCount").value(0)).andExpect(jsonPath("$.data.liked").value(false));
		unlike(liker, ratingId).andExpect(status().isOk()).andExpect(jsonPath("$.data.likeCount").value(0));
	}

	@Test
	void 나만_보기_리뷰나_리뷰_없는_평가에는_좋아요를_누를_수_없다() throws Exception {
		rate(writer, 9);
		Long ratingId = ratingId(writer);
		TestUser liker = newUser();

		like(liker, ratingId).andExpect(status().isNotFound()).andExpect(jsonPath("$.data.code").value("REVIEW_NOT_FOUND"));
		review(writer, "나만 보기", false);
		like(liker, ratingId).andExpect(status().isNotFound());
		like(liker, 999_999_999L).andExpect(status().isNotFound());
	}

	/* ========================= 태그만 있는 리뷰 ========================= */

	@Test
	void 글_없이_태그만_달아도_리뷰_목록과_리뷰_수에_들어간다() throws Exception {
		rate(writer, 9);
		tags(writer, "[\"드라이브\",\"카페\"]", null);

		reviews(null, "LATEST")
			.andExpect(jsonPath("$.data.totalElements").value(1))
			.andExpect(jsonPath("$.data.content[0].review").value(nullValue()))
			.andExpect(jsonPath("$.data.content[0].tags[*].name").value(containsInAnyOrder("드라이브", "카페")));
		assertThat(trackReviewCount()).isEqualTo(1);
		like(newUser(), ratingId(writer)).andExpect(status().isOk());

		// 글을 더하고 지워도 태그가 남아 있으면 한 번만 세고 좋아요도 남는다
		review(writer, "글도 썼어요", null).andExpect(status().isOk());
		assertThat(trackReviewCount()).isEqualTo(1);
		deleteReview(writer);
		assertThat(trackReviewCount()).isEqualTo(1);
		reviews(null, "LATEST").andExpect(jsonPath("$.data.content[0].likeCount").value(1));

		// 태그까지 지우면 목록에서 빠지고 좋아요도 지워진다
		tags(writer, "[]", null);
		reviews(null, "LATEST").andExpect(jsonPath("$.data.totalElements").value(0));
		assertThat(trackReviewCount()).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT like_count FROM track_ratings WHERE id = ?", Integer.class,
			ratingId(writer))).isZero();
	}

	@Test
	void 태그만_단_리뷰도_나만_보기로_저장할_수_있다() throws Exception {
		rate(writer, 9);
		tags(writer, "[\"카페\"]", false);

		reviews(null, "LATEST").andExpect(jsonPath("$.data.totalElements").value(0));
		like(newUser(), ratingId(writer)).andExpect(status().isNotFound());
		tags(writer, "[\"카페\"]", null);   // 보내지 않으면 그대로
		reviews(null, "LATEST").andExpect(jsonPath("$.data.totalElements").value(0));
		tags(writer, "[\"카페\"]", true);
		reviews(null, "LATEST").andExpect(jsonPath("$.data.totalElements").value(1));
	}

	@Test
	void 태그만_있는_평가를_지우면_리뷰_수도_줄어든다() throws Exception {
		rate(writer, 9);
		tags(writer, "[\"카페\"]", null);
		mockMvc.perform(delete("/api/tracks/{id}/rating", trackId).header(HttpHeaders.AUTHORIZATION, writer.bearer()))
			.andExpect(status().isNoContent());

		assertThat(trackReviewCount()).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT review_count FROM user_stats WHERE user_id = ?", Integer.class,
			writer.id())).isZero();
	}

	@Test
	void 숨긴_태그만_있으면_목록에_나오지_않는다() throws Exception {
		String name = "h" + trackId.substring(1);
		rate(writer, 9);
		tags(writer, "[\"" + name + "\"]", null);
		jdbcTemplate.update("UPDATE tags SET status = 'HIDDEN' WHERE name = ?", name);

		reviews(null, "LATEST").andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 사용자_평가_목록의_리뷰만_보기에도_태그만_있는_평가가_나온다() throws Exception {
		rate(writer, 9);
		tags(writer, "[\"카페\"]", null);
		String url = "/api/users/{id}/ratings";

		mockMvc.perform(get(url, writer.id()).param("type", "TRACK").param("reviewOnly", "true"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[0].tags[0].name").value("카페"));
	}

	@Test
	void 태그만_단_리뷰도_신고할_수_있다() throws Exception {
		rate(writer, 9);
		String body = "{\"targetType\":\"TRACK_REVIEW\",\"targetId\":%d,\"reason\":\"SPAM\"}".formatted(ratingId(writer));
		TestUser reporter = newUser();
		var request = post("/api/reports").header(HttpHeaders.AUTHORIZATION, reporter.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(body);

		mockMvc.perform(request).andExpect(status().isNotFound());
		tags(writer, "[\"카페\"]", null);
		mockMvc.perform(request).andExpect(status().isCreated());
	}

	/* ========================= 헬퍼 ========================= */

	private void rate(TestUser who, int score) throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/rating", trackId).header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"score\":" + score + "}")).andExpect(status().isOk());
	}

	private ResultActions review(TestUser who, String text, Boolean isPublic) throws Exception {
		String body = objectMapper.writeValueAsString(isPublic == null
			? java.util.Map.of("review", text) : java.util.Map.of("review", text, "isPublic", isPublic));
		return mockMvc.perform(put("/api/tracks/{id}/rating/review", trackId).header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private void tags(TestUser who, String names, Boolean isPublic) throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/tags", trackId).header(HttpHeaders.AUTHORIZATION, who.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"tags\":" + names + ",\"isPublic\":" + isPublic + "}"))
			.andExpect(status().isOk());
	}

	private void deleteReview(TestUser who) throws Exception {
		mockMvc.perform(delete("/api/tracks/{id}/rating/review", trackId).header(HttpHeaders.AUTHORIZATION, who.bearer()))
			.andExpect(status().isNoContent());
	}

	private ResultActions reviews(TestUser viewer, String sort) throws Exception {
		var request = get("/api/tracks/{id}/reviews", trackId).param("sort", sort);
		if (viewer != null) {
			request.header(HttpHeaders.AUTHORIZATION, viewer.bearer());
		}
		return mockMvc.perform(request);
	}

	private ResultActions like(TestUser who, Long ratingId) throws Exception {
		return mockMvc.perform(put("/api/track-ratings/{id}/like", ratingId).header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private ResultActions unlike(TestUser who, Long ratingId) throws Exception {
		return mockMvc.perform(delete("/api/track-ratings/{id}/like", ratingId).header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private Long ratingId(TestUser who) {
		return jdbcTemplate.queryForObject("""
			SELECT r.id FROM track_ratings r JOIN tracks t ON t.id = r.track_id WHERE r.user_id = ? AND t.apple_id = ?
			""", Long.class, who.id(), trackId);
	}

	private int trackReviewCount() {
		return jdbcTemplate.queryForObject("""
			SELECT s.review_count FROM track_stats s JOIN tracks t ON t.id = s.track_id WHERE t.apple_id = ?
			""", Integer.class, trackId);
	}
}
