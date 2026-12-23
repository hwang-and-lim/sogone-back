package org.example.sogone.chart;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import tools.jackson.databind.JsonNode;

/** 차트·취향 리포트. 고유 장르로 곡을 만들어 다른 테스트 데이터와 섞이지 않게 장르 조건으로 확인한다 */
class ChartAndReportApiIntegrationTest extends IntegrationTestSupport {
	@Autowired
	private CatalogUpsertService catalogUpsertService;

	private String key;
	private Long genreId;

	@BeforeEach
	void setUp() {
		key = UUID.randomUUID().toString().substring(0, 8);
		genreId = jdbcTemplate.queryForObject("""
			INSERT INTO genres (name, slug, sort_order) VALUES (?, ?, 999) RETURNING id""", Long.class,
			"장르" + key, "ch-" + key);
	}

	/* ========================= 주간 차트 ========================= */

	@Test
	void 주간_차트는_이번_주_평가_수_순이고_장르로_거른다() throws Exception {
		String one = saveTrack("1", LocalDate.of(2020, 1, 1));
		String two = saveTrack("2", LocalDate.of(2020, 1, 1));
		saveTrack("3", LocalDate.of(2020, 1, 1));   // 평가 없음 → 차트에 없음
		List<TestUser> users = List.of(newUser(), newUser(), newUser());
		for (TestUser user : users) {
			rate(user, two, 8);
		}
		rate(users.getFirst(), one, 10);
		// 지난주 평가는 이번 주 차트에 들어가지 않는다
		jdbcTemplate.update("""
			INSERT INTO track_weekly_stats (week_start, track_id, rating_count, rating_sum)
			VALUES (date_trunc('week', now())::date - 7, ?, 50, 400)""", trackId(one));

		JsonNode chart = data(mockMvc.perform(get("/api/charts/weekly").param("genreId", genreId.toString()))
			.andExpect(status().isOk()));

		assertThat(chart.path("weekStart").asString()).isEqualTo(
			jdbcTemplate.queryForObject("SELECT date_trunc('week', now())::date::text", String.class));
		JsonNode items = chart.path("items");
		assertThat(items.size()).isEqualTo(2);
		assertThat(items.get(0).path("rank").asInt()).isEqualTo(1);
		assertThat(items.get(0).path("track").path("appleId").asString()).isEqualTo(two);
		assertThat(items.get(0).path("weeklyRatingCount").asInt()).isEqualTo(3);
		assertThat(items.get(0).path("rating").path("count").asInt()).isEqualTo(3);
		assertThat(items.get(1).path("track").path("appleId").asString()).isEqualTo(one);
		assertThat(items.get(1).path("rank").asInt()).isEqualTo(2);
	}

	@Test
	void 장르가_없으면_전체_차트_size가_0이면_400_로그인_없이_볼_수_있다() throws Exception {
		JsonNode items = data(mockMvc.perform(get("/api/charts/weekly").param("size", "5"))
			.andExpect(status().isOk())).path("items");
		assertThat(items.size()).isLessThanOrEqualTo(5);
		for (int i = 1; i < items.size(); i++) {
			assertThat(items.get(i).path("weeklyRatingCount").asInt())
				.isLessThanOrEqualTo(items.get(i - 1).path("weeklyRatingCount").asInt());
		}
		mockMvc.perform(get("/api/charts/weekly").param("size", "0")).andExpect(status().isBadRequest());
	}

	/* ========================= 신보 ========================= */

	@Test
	void 신보는_최근_90일_평가_5개_이상_평균_높은_순() throws Exception {
		LocalDate recent = LocalDate.now().minusDays(10);
		String good = albumOf(saveTrack("G", recent));
		String better = albumOf(saveTrack("B", recent));
		String few = albumOf(saveTrack("F", recent));
		String old = albumOf(saveTrack("O", LocalDate.now().minusDays(200)));
		albumStats(good, 5, 40);     // ★4.0
		albumStats(better, 6, 54);   // ★4.5
		albumStats(few, 4, 40);      // 평가 4개 → 제외
		albumStats(old, 10, 100);    // 90일 지남 → 제외

		JsonNode items = data(mockMvc.perform(get("/api/charts/new-releases").param("genreId", genreId.toString()))
			.andExpect(status().isOk())).path("items");

		List<String> ids = new ArrayList<>();
		items.forEach(i -> ids.add(i.path("album").path("appleId").asString()));
		assertThat(ids).containsExactly(better, good);
		assertThat(items.get(0).path("rating").path("average").asDouble()).isEqualTo(4.5);
		assertThat(items.get(0).path("album").path("releaseDate").asString()).isEqualTo(recent.toString());
	}

	/* ========================= 취향 리포트 ========================= */

	@Test
	void 평가_30개_미만이면_LOCKED로_개수와_다음_단계만() throws Exception {
		TestUser user = newUser();
		rateMany(user, 5, 2015);

		JsonNode report = report(user);
		assertThat(report.path("level").asString()).isEqualTo("LOCKED");
		assertThat(report.path("ratingCount").asInt()).isEqualTo(5);
		assertThat(report.path("nextLevel").path("level").asString()).isEqualTo("BASIC");
		assertThat(report.path("nextLevel").path("remaining").asInt()).isEqualTo(25);
		assertThat(report.has("scoreDistribution")).isFalse();
		assertThat(report.has("topGenres")).isFalse();
	}

	@Test
	void 평가_30개_이상이면_BASIC_별점_분포_장르_아티스트() throws Exception {
		TestUser user = newUser();
		rateMany(user, 30, 2015);

		JsonNode report = report(user);
		assertThat(report.path("level").asString()).isEqualTo("BASIC");
		assertThat(report.path("nextLevel").path("level").asString()).isEqualTo("DETAILED");
		JsonNode distribution = report.path("scoreDistribution");
		assertThat(distribution.path("histogram").size()).isEqualTo(10);
		assertThat(distribution.path("histogram").get(7).asInt()).isEqualTo(30);   // 모두 8점
		assertThat(distribution.path("average").asDouble()).isEqualTo(4.0);
		assertThat(distribution.path("tendency").asString()).isIn("GENEROUS", "BALANCED", "STRICT");
		assertThat(report.path("topGenres").get(0).path("genre").path("id").asLong()).isEqualTo(genreId);
		assertThat(report.path("topGenres").get(0).path("ratio").asDouble()).isEqualTo(1.0);
		assertThat(report.path("topArtists").get(0).path("ratingCount").asInt()).isEqualTo(30);
		assertThat(report.has("decades")).isFalse();
		assertThat(report.has("keyword")).isFalse();
	}

	@Test
	void 평가_100개_이상이면_DETAILED_연대_태그_한줄요약() throws Exception {
		TestUser user = newUser();
		rateMany(user, 60, 1995);
		rateMany(user, 40, 2015);
		Long tagId = jdbcTemplate.queryForObject("INSERT INTO tags (name) VALUES (?) RETURNING id", Long.class,
			"새벽" + key);
		jdbcTemplate.update("""
			INSERT INTO track_tags (user_id, track_id, tag_id)
			SELECT ?, track_id, ? FROM track_ratings WHERE user_id = ? LIMIT 7""", user.id(), tagId, user.id());

		JsonNode report = report(user);
		assertThat(report.path("level").asString()).isEqualTo("DETAILED");
		assertThat(report.has("nextLevel")).isFalse();
		assertThat(report.path("decades").get(0).path("decade").asInt()).isEqualTo(1990);
		assertThat(report.path("decades").get(0).path("ratio").asDouble()).isEqualTo(0.6);
		assertThat(report.path("topTags").get(0).path("tag").path("name").asString()).isEqualTo("새벽" + key);
		assertThat(report.path("topTags").get(0).path("count").asInt()).isEqualTo(7);
		assertThat(report.path("keyword").asString()).startsWith("새벽" + key + " 장르" + key + " ");
	}

	@Test
	void 리포트는_로그인이_필요하다() throws Exception {
		mockMvc.perform(get("/api/me/taste-report")).andExpect(status().isUnauthorized());
	}

	/* ========================= 헬퍼 ========================= */

	private String saveTrack(String suffix, LocalDate date) {
		String appleId = "ch" + suffix + key;
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범 " + suffix, "가수", date, null, null, null, 1,
			true, List.of(), null, null, null);
		catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, "곡 " + suffix, "가수", "앨범", 180_000L,
			date, null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + key, "가수" + key, null, null))));
		Long trackId = trackId(appleId);
		jdbcTemplate.update("DELETE FROM track_genres WHERE track_id = ?", trackId);
		jdbcTemplate.update("INSERT INTO track_genres (track_id, genre_id, is_primary) VALUES (?, ?, true)",
			trackId, genreId);
		jdbcTemplate.update("UPDATE albums SET primary_genre_id = ? WHERE apple_id = ?", genreId, "AL" + appleId);
		return appleId;
	}

	/** 곡을 count개 만들고 8점으로 평가 (DB에 직접: 통계 테이블은 건드리지 않음) */
	private void rateMany(TestUser user, int count, int year) {
		String prefix = "m" + year + UUID.randomUUID().toString().substring(0, 6);
		String first = saveTrack(prefix + "0", LocalDate.of(year, 6, 1));
		Long albumId = jdbcTemplate.queryForObject("SELECT album_id FROM tracks WHERE apple_id = ?", Long.class,
			first);
		Long artistId = jdbcTemplate.queryForObject("SELECT id FROM artists WHERE apple_id = ?", Long.class,
			"AR" + key);
		jdbcTemplate.update("""
			INSERT INTO tracks (album_id, apple_id, title, artist_display_name, release_date, synced_at)
			SELECT ?, ? || g, '곡', '가수', ?, now() FROM generate_series(1, ?) g""",
			albumId, prefix + "-", LocalDate.of(year, 6, 1), count - 1);
		jdbcTemplate.update("""
			INSERT INTO track_genres (track_id, genre_id, is_primary)
			SELECT id, ?, true FROM tracks WHERE apple_id LIKE ?""", genreId, prefix + "-%");
		jdbcTemplate.update("""
			INSERT INTO track_artists (track_id, artist_id, position)
			SELECT id, ?, 1 FROM tracks WHERE apple_id LIKE ?""", artistId, prefix + "-%");
		jdbcTemplate.update("""
			INSERT INTO track_ratings (user_id, track_id, score)
			SELECT ?, id, 8 FROM tracks WHERE apple_id = ? OR apple_id LIKE ?""", user.id(), first, prefix + "-%");
	}

	private void rate(TestUser user, String appleId, int score) throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/rating", appleId).header(HttpHeaders.AUTHORIZATION, user.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"score\":" + score + "}"))
			.andExpect(status().isOk());
	}

	private JsonNode report(TestUser user) throws Exception {
		return data(mockMvc.perform(get("/api/me/taste-report").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(status().isOk()));
	}

	private String albumOf(String trackAppleId) {
		return "AL" + trackAppleId;
	}

	private void albumStats(String albumAppleId, int count, long sum) {
		jdbcTemplate.update("""
			INSERT INTO album_stats (album_id, rating_count, rating_sum)
			SELECT id, ?, ? FROM albums WHERE apple_id = ?""", count, sum, albumAppleId);
	}

	private Long trackId(String appleId) {
		return jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class, appleId);
	}
}
