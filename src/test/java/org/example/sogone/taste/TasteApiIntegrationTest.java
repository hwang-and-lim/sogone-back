package org.example.sogone.taste;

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
import org.example.sogone.outbox.OutboxProcessor;
import org.example.sogone.support.IntegrationTestSupport;
import org.example.sogone.taste.repository.SimilarTrackRepository;
import org.example.sogone.taste.service.TasteBatch;
import org.example.sogone.taste.service.TasteProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import tools.jackson.databind.JsonNode;

class TasteApiIntegrationTest extends IntegrationTestSupport {
	@Autowired
	private CatalogUpsertService catalogUpsertService;
	@Autowired
	private OutboxProcessor outboxProcessor;
	@Autowired
	private TasteProfileService tasteProfileService;
	@Autowired
	private TasteBatch tasteBatch;
	@Autowired
	private SimilarTrackRepository similarTrackRepository;

	private String key;

	@BeforeEach
	void setUp() {
		key = UUID.randomUUID().toString().substring(0, 8);
	}

	/* ========================= 취향 프로필 ========================= */

	@Test
	void 곡을_평가하면_이벤트_처리로_그_사용자의_프로필이_계산된다() throws Exception {
		TestUser user = newUser();
		String track = saveTrack("A", "ar1-" + key, 2015);

		rate(user, track, 10);
		outboxProcessor.run();

		JsonNode profile = profile(user.id());
		assertThat(profile.path("artist").path(artistId("ar1-" + key)).asDouble()).isPositive();
		assertThat(profile.path("decade").path("2010").asDouble()).isPositive();
		assertThat(profile.path("genre").isEmpty()).isFalse();
		assertThat(jdbcTemplate.queryForObject("SELECT avg_score FROM user_taste_profiles WHERE user_id = ?",
			Double.class, user.id())).isEqualTo(10.0);
	}

	@Test
	void 높은_별점_들어볼래요는_긍정_낮은_별점_관심없어요는_부정으로_반영된다() throws Exception {
		TestUser user = newUser();
		String loved = saveTrack("L", "love-" + key, 2020);
		String wished = saveTrack("W", "wish-" + key, 2020);
		String hated = saveTrack("H", "hate-" + key, 2020);
		String skipped = saveTrack("S", "skip-" + key, 2020);

		rate(user, loved, 10);
		rate(user, hated, 2);
		mockMvc.perform(put("/api/me/wishlist/{id}", wished).header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(status().is2xxSuccessful());
		jdbcTemplate.update("INSERT INTO rec_feedback (user_id, track_id, type) VALUES (?, ?, 'NOT_INTERESTED')",
			user.id(), trackId(skipped));
		tasteProfileService.recompute(user.id());

		JsonNode artists = profile(user.id()).path("artist");
		double love = artists.path(artistId("love-" + key)).asDouble();
		double wish = artists.path(artistId("wish-" + key)).asDouble();
		assertThat(love).isGreaterThan(wish);
		assertThat(wish).isPositive();
		assertThat(artists.path(artistId("hate-" + key)).asDouble()).isNegative();
		assertThat(artists.path(artistId("skip-" + key)).asDouble()).isNegative();
	}

	@Test
	void 추천_글에_첨부한_곡과_내가_단_태그가_반영된다() throws Exception {
		TestUser user = newUser();
		String track = saveTrack("P", "post-" + key, 2020);
		Long tagId = tag("tag-" + key);
		jdbcTemplate.update("INSERT INTO track_tags (user_id, track_id, tag_id) VALUES (?, ?, ?)",
			user.id(), trackId(track), tagId);
		Long genreId = jdbcTemplate.queryForObject("SELECT genre_id FROM track_genres WHERE track_id = ? LIMIT 1",
			Long.class, trackId(track));
		Long postId = jdbcTemplate.queryForObject("""
			INSERT INTO posts (user_id, type, genre_id, title, body) VALUES (?, 'RECOMMEND', ?, '추천', '좋아요')
			RETURNING id""", Long.class, user.id(), genreId);
		jdbcTemplate.update("INSERT INTO post_tracks (post_id, position, track_id) VALUES (?, 1, ?)",
			postId, trackId(track));

		tasteProfileService.recompute(user.id());

		JsonNode profile = profile(user.id());
		assertThat(profile.path("artist").path(artistId("post-" + key)).asDouble()).isPositive();
		assertThat(profile.path("tag").path(tagId.toString()).asDouble()).isPositive();
	}

	@Test
	void 평균_별점_보정_후한_사람의_별점은_덜_강하게_짠_사람의_별점은_더_강하게() {
		double generous = TasteWeights.ratingSignal(9, 9.5, 10, false);
		double strict = TasteWeights.ratingSignal(9, 5.0, 10, false);
		double fewRatings = TasteWeights.ratingSignal(9, 5.0, 2, false);

		assertThat(strict).isGreaterThan(fewRatings).isGreaterThan(generous);
		assertThat(TasteWeights.ratingSignal(9, null, 0, true)).isGreaterThan(fewRatings);
	}

	/* ========================= 비슷한 곡 ========================= */

	@Test
	void 내용이_겹칠수록_비슷한_곡_위에_온다() throws Exception {
		TestUser user = newUser();
		String a = saveTrack("A", "same-" + key, 2010);
		String b = saveTrack("B", "same-" + key, 2010);
		String c = saveTrack("C", "other-" + key, 1980);
		Long tagId = tag("tag-" + key);
		for (String track : List.of(a, b)) {
			jdbcTemplate.update("INSERT INTO track_tags (user_id, track_id, tag_id) VALUES (?, ?, ?)",
				user.id(), trackId(track), tagId);
		}
		for (String track : List.of(a, b, c)) {
			rate(user, track, 8);
		}

		tasteBatch.rebuildSimilarTracks();

		List<String> similar = similar(a, 50);
		assertThat(similar.getFirst()).isEqualTo(b);
		assertThat(jdbcTemplate.queryForObject("""
			SELECT count(*) FROM similar_tracks WHERE source = 'CONTENT' AND track_id = ?""", Integer.class,
			trackId(a))).isLessThanOrEqualTo(50);
	}

	@Test
	void 함께_높게_평가된_곡_CF가_내용_기반보다_먼저_온다() throws Exception {
		String a = saveTrack("A", "same-" + key, 2010);
		String b = saveTrack("B", "same-" + key, 2010);
		String c = saveTrack("C", "other-" + key, 1990);
		List<TestUser> users = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			users.add(newUser());
		}
		for (TestUser user : users) {
			rate(user, a, 9);
			rate(user, c, 8);
		}
		rate(users.getFirst(), b, 6);   // B는 평가만 있고 함께 높게 평가되지는 않음

		tasteBatch.rebuildSimilarTracks();
		assertThat(similarTrackRepository.rebuildCf(3)).isPositive();

		List<String> similar = similar(a, 50);
		assertThat(similar.subList(0, 2)).containsExactly(c, b);
		assertThat(similar).doesNotHaveDuplicates();
	}

	@Test
	void 저장되지_않은_곡은_빈_목록_size가_0이면_400() throws Exception {
		assertThat(similar("nope-" + key, 10)).isEmpty();
		mockMvc.perform(get("/api/tracks/{id}/similar", "x").param("size", "0"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void 평가가_없는_곡은_같은_아티스트_3곡_같은_장르_나머지_아티스트_순으로_채운다() throws Exception {
		String genre = "g-" + key;
		Long genreId = jdbcTemplate.queryForObject(
			"INSERT INTO genres (name, slug, sort_order) VALUES (?, ?, 999) RETURNING id", Long.class, genre, genre);
		String me = saveTrack("M", "me-" + key, 2010);
		List<String> mine = new ArrayList<>();
		for (int i = 1; i <= 5; i++) {
			mine.add(saveTrack("m" + i, "me-" + key, 2010 + i));
		}
		String near = saveTrack("N", "o1-" + key, 2011);
		String far = saveTrack("F", "o2-" + key, 1980);
		String gone = saveTrack("G", "o3-" + key, 2010);
		jdbcTemplate.update("UPDATE tracks SET available = FALSE WHERE apple_id = ?", gone);
		String instrumental = saveTrack("I", "me-" + key, 2010);
		jdbcTemplate.update("UPDATE tracks SET title = '노래 (Instrumental)' WHERE apple_id = ?", instrumental);
		String sameSong = saveTrack("X", "me-" + key, 2010);
		jdbcTemplate.update("UPDATE tracks SET title = '곡 m' WHERE apple_id = ?", sameSong);
		jdbcTemplate.update("UPDATE tracks SET title = '곡 M' WHERE apple_id = ?", me);
		for (String id : List.of(me, near, far, gone)) {
			jdbcTemplate.update("DELETE FROM track_genres WHERE track_id = ?", trackId(id));
			jdbcTemplate.update("INSERT INTO track_genres (track_id, genre_id, is_primary) VALUES (?, ?, TRUE)",
				trackId(id), genreId);
		}

		List<String> expected = List.of(mine.get(0), mine.get(1), mine.get(2), near, far, mine.get(3), mine.get(4));
		assertThat(similar(me, 50)).isEqualTo(expected);
		assertThat(similar(me, 4)).isEqualTo(expected.subList(0, 4));

		// 곡 상세에도 같은 순서로 온다 (비로그인)
		JsonNode detail = data(mockMvc.perform(get("/api/tracks/{id}", me)).andExpect(status().isOk()));
		List<String> inDetail = new ArrayList<>();
		detail.path("similarTracks").forEach(item -> inDetail.add(item.path("track").path("appleId").asString()));
		assertThat(inDetail).isEqualTo(expected);
		assertThat(detail.path("similarTracks").get(0).path("rating").path("count").asInt()).isZero();
	}

	@Test
	void 곡_상세의_비슷한_곡은_최대_10곡이다() throws Exception {
		String me = saveTrack("M", "many-" + key, 2010);
		for (int i = 0; i < 12; i++) {
			saveTrack("n" + i, "many-" + key, 2010);
		}
		JsonNode detail = data(mockMvc.perform(get("/api/tracks/{id}", me)).andExpect(status().isOk()));
		assertThat(detail.path("similarTracks").size()).isEqualTo(10);

		// 장르가 기타(etc)뿐인 곡은 장르로 채우지 않는다
		assertThat(similar(saveTrack("E", "alone-" + key, 2010), 50)).isEmpty();
	}

	/* ========================= 헬퍼 ========================= */

	private String saveTrack(String suffix, String artistKey, int year) {
		String appleId = "ts" + suffix + key;
		LocalDate date = LocalDate.of(year, 1, 1);
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범", "가수", date, null, null, null, 1, true,
			List.of(), null, null, null);
		catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, "곡 " + suffix, "가수", "앨범", 180_000L,
			date, null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + artistKey, "가수", null, null))));
		return appleId;
	}

	private void rate(TestUser user, String appleId, int score) throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/rating", appleId).header(HttpHeaders.AUTHORIZATION, user.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"score\":" + score + "}"))
			.andExpect(status().isOk());
	}

	private List<String> similar(String appleId, int size) throws Exception {
		JsonNode items = data(mockMvc.perform(get("/api/tracks/{id}/similar", appleId).param("size", "" + size))
			.andExpect(status().isOk()));
		List<String> ids = new ArrayList<>();
		items.forEach(item -> ids.add(item.path("track").path("appleId").asString()));
		return ids;
	}

	private JsonNode profile(Long userId) {
		String json = jdbcTemplate.queryForObject("""
			SELECT json_build_object('genre', genre_weights, 'tag', tag_weights, 'artist', artist_weights,
			                         'decade', decade_weights)::text
			FROM user_taste_profiles WHERE user_id = ?""", String.class, userId);
		return objectMapper.readTree(json);
	}

	private Long trackId(String appleId) {
		return jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class, appleId);
	}

	private String artistId(String artistKey) {
		return jdbcTemplate.queryForObject("SELECT id FROM artists WHERE apple_id = ?", Long.class, "AR" + artistKey)
			.toString();
	}

	private Long tag(String name) {
		return jdbcTemplate.queryForObject("INSERT INTO tags (name) VALUES (?) RETURNING id", Long.class, name);
	}
}
