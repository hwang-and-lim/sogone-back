package org.example.sogone.rating;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogAlbumDetail;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/** 내 평가 목록 (GET /api/me/ratings) */
class MyRatingsApiIntegrationTest extends IntegrationTestSupport {

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private TestUser me;
	private String key;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
		key = UUID.randomUUID().toString().substring(0, 8);
	}

	@Test
	void 곡_평가를_최신순으로_보여_주고_나만_보기_리뷰도_보인다() throws Exception {
		Long first = rateTrack("첫 곡", 6, null, true);
		Long second = rateTrack("둘째 곡", 9, "나만 보는 리뷰", false);
		jdbcTemplate.update("UPDATE track_ratings SET updated_at = now() - interval '1 day' WHERE id = ?", first);

		myRatings("type", "TRACK")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[*].ratingId").value(contains(second.intValue(), first.intValue())))
			.andExpect(jsonPath("$.data.content[0].review").value("나만 보는 리뷰"))
			.andExpect(jsonPath("$.data.content[0].isPublic").value(false))
			.andExpect(jsonPath("$.data.content[0].track.title").value("둘째 곡"))
			.andExpect(jsonPath("$.data.content[0].album").value(nullValue()))
			.andExpect(jsonPath("$.data.totalElements").value(2));
	}

	@Test
	void 별점_필터와_정렬_별점별_개수() throws Exception {
		rateTrack("a", 9, null, true);
		rateTrack("b", 9, null, true);
		rateTrack("c", 3, null, true);

		myRatings("score", "9")
			.andExpect(jsonPath("$.data.totalElements").value(2))
			.andExpect(jsonPath("$.data.content[*].score", everyItem(is(9))))
			// 별점별 개수는 필터와 상관없이 전체 기준, 없는 별점은 0
			.andExpect(jsonPath("$.data.scoreCounts.9").value(2))
			.andExpect(jsonPath("$.data.scoreCounts.3").value(1))
			.andExpect(jsonPath("$.data.scoreCounts.1").value(0));
		myRatings("sort", "SCORE_ASC").andExpect(jsonPath("$.data.content[0].score").value(3));
		myRatings("sort", "SCORE_DESC").andExpect(jsonPath("$.data.content[0].score").value(9));
	}

	@Test
	void 앨범_평가는_type_ALBUM으로_따로_본다() throws Exception {
		rateTrack("곡", 8, null, true);
		Long albumId = catalogUpsertService.albumUpsert(new CatalogAlbumDetail(
			album("AL-" + key + "-x", "앨범 평가 대상"), List.of(), List.of()));
		jdbcTemplate.update("INSERT INTO album_ratings (user_id, album_id, score) VALUES (?, ?, 7)", me.id(), albumId);

		myRatings("type", "ALBUM")
			.andExpect(jsonPath("$.data.totalElements").value(1))
			.andExpect(jsonPath("$.data.content[0].album.title").value("앨범 평가 대상"))
			.andExpect(jsonPath("$.data.content[0].track").value(nullValue()))
			.andExpect(jsonPath("$.data.scoreCounts.7").value(1));
	}

	@Test
	void 잘못된_별점_필터는_400이고_로그인이_필요하다() throws Exception {
		myRatings("score", "11").andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/me/ratings")).andExpect(status().isUnauthorized());
	}

	@Test
	void 사용자별_최신순_인덱스가_있다() {
		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(*) FROM pg_indexes WHERE indexname IN ('idx_track_ratings_user_updated', 'idx_album_ratings_user_updated')",
			Integer.class)).isEqualTo(2);
	}

	private org.springframework.test.web.servlet.ResultActions myRatings(String... params) throws Exception {
		var request = get("/api/me/ratings").header(HttpHeaders.AUTHORIZATION, me.bearer());
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mockMvc.perform(request);
	}

	private Long rateTrack(String title, int score, String review, boolean isPublic) {
		String id = "T" + Math.abs((title + key).hashCode()) + key;
		Long trackId = catalogUpsertService.trackUpsert(new CatalogTrack(id, null, title, "가수", "앨범", 1L,
			LocalDate.of(2025, 1, 1), null, null, 1, 1, List.of(), null, null, null, null, true,
			album("AL" + id, "앨범"), List.of(new CatalogArtist("AR" + key, "가수", null, null))));
		return jdbcTemplate.queryForObject("""
			INSERT INTO track_ratings (user_id, track_id, score, review, is_public) VALUES (?, ?, ?, ?, ?) RETURNING id
			""", Long.class, me.id(), trackId, score, review, isPublic);
	}

	private CatalogAlbum album(String id, String title) {
		return new CatalogAlbum(id, title, "가수", LocalDate.of(2025, 1, 1), null, null, null, 1, false, List.of(), null,
			null, null);
	}
}
