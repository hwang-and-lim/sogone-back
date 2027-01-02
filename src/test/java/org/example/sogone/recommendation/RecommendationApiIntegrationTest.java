package org.example.sogone.recommendation;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.outbox.OutboxEventTypes;
import org.example.sogone.outbox.OutboxProcessor;
import org.example.sogone.outbox.OutboxRepository;
import org.example.sogone.recommendation.dto.RecSection;
import org.example.sogone.recommendation.repository.CandidateRepository;
import org.example.sogone.recommendation.service.CandidateService;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.JsonNode;

/**
 * 홈·추천 API.
 * 테스트마다 고유한 장르·아티스트로 곡을 만들어 다른 테스트의 곡이 후보에 섞이지 않게 한다
 */
class RecommendationApiIntegrationTest extends IntegrationTestSupport {
	@Autowired
	CandidateRepository candidateRepository;
	@Autowired
	private CatalogUpsertService catalogUpsertService;
	@Autowired
	private OutboxProcessor outboxProcessor;
	@Autowired
	private OutboxRepository outboxRepository;
	@Autowired
	private CandidateService candidateService;

	private String key;
	private Long genreId;
	private TestUser user;
	/** a: ★5 준 곡, b·c: 같은 아티스트 후보, d: 들어볼래요, e: 관심 없어요 */
	private String a, b, c, d, e;

	@BeforeEach
	void setUp() throws Exception {
		key = UUID.randomUUID().toString().substring(0, 8);
		genreId = jdbcTemplate.queryForObject("""
			INSERT INTO genres (name, slug, sort_order) VALUES (?, ?, 999) RETURNING id""", Long.class,
			"장르" + key, "rec-" + key);
		user = newUser();
		jdbcTemplate.update("UPDATE users SET onboarded_at = now() WHERE id = ?", user.id());
		a = saveTrack("A");
		b = saveTrack("B");
		c = saveTrack("C");
		d = saveTrack("D");
		e = saveTrack("E");
	}

	/** ★5 평가·들어볼래요·관심 없어요를 남기고 이벤트를 처리해 후보를 만든다 */
	private void prepareCandidates() throws Exception {
		rate(user, a, 10);
		mockMvc.perform(put("/api/me/wishlist/{id}", d).header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(status().is2xxSuccessful());
		feedback(user, e, "NOT_INTERESTED", null).andExpect(status().isNoContent());
		outboxProcessor.run();
	}

	/* ========================= 홈 ========================= */

	@Test
	void 온보딩_전이면_409() throws Exception {
		TestUser fresh = newUser();
		mockMvc.perform(get("/api/home").header(HttpHeaders.AUTHORIZATION, fresh.bearer()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("NOT_ONBOARDED"));
		mockMvc.perform(get("/api/recommendations/FOR_YOU").header(HttpHeaders.AUTHORIZATION, fresh.bearer()))
			.andExpect(status().isConflict());
	}

	@Test
	void 온보딩_이벤트_처리_전엔_준비중_처리_후엔_섹션이_온다() throws Exception {
		rate(user, a, 10);
		outboxProcessor.run();
		jdbcTemplate.update("DELETE FROM recommendation_candidates WHERE user_id = ?", user.id());
		outboxRepository.append("USER", user.id(), OutboxEventTypes.ONBOARDING_COMPLETED,
			"{\"userId\":" + user.id() + "}");

		JsonNode preparing = home(user);
		assertThat(preparing.path("preparing").asBoolean()).isTrue();
		assertThat(preparing.path("sections").isEmpty()).isTrue();

		outboxProcessor.run();
		JsonNode ready = home(user);
		assertThat(ready.has("preparing")).isFalse();
		assertThat(sectionNames(ready)).contains("FOR_YOU");
	}

	@Test
	void 홈은_인사말_오늘의_추천_섹션_커뮤니티를_주고_노출을_기록한다() throws Exception {
		prepareCandidates();

		JsonNode home = home(user);

		assertThat(home.path("greeting").path("ratingCount").asInt()).isEqualTo(1);
		assertThat(home.path("greeting").path("nickname").asString()).isNotBlank();
		assertThat(home.path("today").path("date").asString()).isEqualTo(LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).toString());
		assertThat(home.path("today").path("items").size()).isBetween(1, 3);
		JsonNode forYou = section(home, "FOR_YOU");
		assertThat(forYou.path("title").asString()).endsWith("님이 좋아할 곡");
		assertThat(appleIds(forYou)).containsExactlyInAnyOrder(b, c);
		JsonNode item = forYou.path("items").get(0);
		assertThat(item.path("reason").asString()).isEqualTo("좋아하는 아티스트 가수" + key);
		assertThat(item.path("myScore").isNull()).isTrue();
		assertThat(item.path("inWishlist").asBoolean()).isFalse();
		assertThat(item.has("rating")).isTrue();
		assertThat(home.path("community").path("title").asString()).isEqualTo("커뮤니티 인기 추천");
		assertThat(home.path("community").path("posts").isArray()).isTrue();

		long impressions = jdbcTemplate.queryForObject(
			"SELECT count(*) FROM recommendation_impressions WHERE user_id = ?", Long.class, user.id());
		int shownItems = home.path("today").path("items").size();
		for (JsonNode section : home.path("sections")) {
			shownItems += section.path("items").size();
		}
		assertThat(impressions).isEqualTo(shownItems);
	}

	@Test
	void 평가_들어볼래요_관심없어요_곡은_후보에_없다() throws Exception {
		prepareCandidates();

		List<String> candidates = jdbcTemplate.queryForList("""
			SELECT DISTINCT t.apple_id FROM recommendation_candidates c JOIN tracks t ON t.id = c.track_id
			WHERE c.user_id = ?""", String.class, user.id());
		assertThat(candidates).contains(b, c).doesNotContain(a, d, e);
	}

	@Test
	void 오늘의_추천은_하루_동안_같다() throws Exception {
		prepareCandidates();

		List<String> first = new ArrayList<>();
		home(user).path("today").path("items").forEach(i -> first.add(i.path("track").path("appleId").asString()));
		List<String> second = new ArrayList<>();
		home(user).path("today").path("items").forEach(i -> second.add(i.path("track").path("appleId").asString()));

		assertThat(first).isNotEmpty().isEqualTo(second);
		assertThat(first).doesNotContain(a, d, e);
	}

	@Test
	void 온보딩에서_고른_곡은_추천에_나오지_않는다() throws Exception {
		addFavorite(b);
		prepareCandidates();
		assertThat(jdbcTemplate.queryForList("SELECT track_id FROM recommendation_candidates WHERE user_id = ?",
			Long.class, user.id())).contains(trackId(c)).doesNotContain(trackId(b));

		// 후보를 만든 뒤에 인생곡으로 넣은 곡도 바로 빠진다
		addFavorite(c);
		JsonNode home = home(user);
		assertThat(home.path("sections").isEmpty()).isTrue();
		assertThat(home.path("today").path("items").isEmpty()).isTrue();
	}

	@Test
	void 이미_후보에_있는_곡도_반주_버전이면_나오지_않는다() throws Exception {
		prepareCandidates();
		String shown = appleIds(home(user).path("today")).getFirst();

		jdbcTemplate.update("UPDATE tracks SET title = title || ' (Inst.)' WHERE apple_id = ?", shown);

		for (int i = 0; i < 5; i++) {
			JsonNode home = home(user);
			assertThat(appleIds(section(home, "FOR_YOU"))).doesNotContain(shown);
			assertThat(appleIds(home.path("today"))).doesNotContain(shown);   // 이미 정해진 오늘의 추천에서도 빠진다
		}
	}

	@Test
	void 오늘의_추천_곡을_평가하면_그_곡만_다른_곡으로_바뀐다() throws Exception {
		saveTrack("F");
		saveTrack("G");
		prepareCandidates();
		List<String> before = appleIds(home(user).path("today"));
		assertThat(before).hasSize(3);

		rate(user, before.get(1), 8);

		List<String> after = appleIds(home(user).path("today"));
		assertThat(after).hasSize(3).doesNotHaveDuplicates().doesNotContain(before.get(1));
		assertThat(after.get(0)).isEqualTo(before.get(0));
		assertThat(after.get(2)).isEqualTo(before.get(2));
	}

	private void addFavorite(String appleId) {
		jdbcTemplate.update("""
			INSERT INTO user_favorite_tracks (user_id, track_id, position, source)
			VALUES (?, ?, 1, 'ONBOARDING_SUGGEST')""", user.id(), trackId(appleId));
	}

	@Test
	void 비슷한_곡_섹션은_기준_곡과_제목을_준다_장르_섹션은_장르를_준다() throws Exception {
		jdbcTemplate.update("""
			INSERT INTO similar_tracks (source, track_id, similar_track_id, similarity, computed_at)
			VALUES ('CONTENT', ?, ?, 0.9, now())""", trackId(a), trackId(b));
		prepareCandidates();

		JsonNode similar = data(sectionCall(user, "SIMILAR_TO", 10));
		assertThat(similar.path("baseTrack").path("appleId").asString()).isEqualTo(a);
		assertThat(similar.path("title").asString()).isEqualTo("★5를 준 「곡 A」과 비슷한 곡");
		assertThat(appleIds(similar)).containsExactly(b);

		JsonNode genre = data(sectionCall(user, "GENRE", 10));
		assertThat(genre.path("genre").path("slug").asString()).isEqualTo("rec-" + key);
		assertThat(genre.path("title").asString()).isEqualTo("최근 즐겨 평가한 장르: 장르" + key);
		assertThat(appleIds(genre)).containsExactlyInAnyOrder(b, c);
	}

	@Test
	void 섹션_새로고침은_size만큼_잘못된_섹션이나_size는_400_커뮤니티는_글을_준다() throws Exception {
		prepareCandidates();

		assertThat(data(sectionCall(user, "FOR_YOU", 1)).path("items").size()).isEqualTo(1);
		sectionCall(user, "NOPE", 10).andExpect(status().isBadRequest());
		sectionCall(user, "FOR_YOU", 0).andExpect(status().isBadRequest());
		sectionCall(user, "TODAY", 10).andExpect(status().isBadRequest());
		JsonNode community = data(sectionCall(user, "COMMUNITY", 10));
		assertThat(community.path("section").asString()).isEqualTo("COMMUNITY");
		assertThat(community.path("posts").isArray()).isTrue();
	}

	@Test
	void 여러_번_새로고침해도_곡과_섹션이_줄지_않는다() throws Exception {
		prepareCandidates();

		for (int i = 0; i < 6; i++) {
			JsonNode home = home(user);
			assertThat(appleIds(section(home, "FOR_YOU"))).containsExactlyInAnyOrder(b, c);
			// 곡이 모자라면 위 섹션과 겹치는 곡으로 채운다
			assertThat(appleIds(section(home, "GENRE"))).containsExactlyInAnyOrder(b, c);
		}
	}

	@Test
	void 새로고침하면_후보_중에서_랜덤으로_뽑는다() throws Exception {
		prepareCandidates();

		Set<String> seen = new HashSet<>();
		for (int i = 0; i < 40 && seen.size() < 2; i++) {
			seen.addAll(appleIds(data(sectionCall(user, "FOR_YOU", 1))));
		}

		assertThat(seen).containsExactlyInAnyOrder(b, c);
	}

	@Test
	void 다른_섹션에_나온_곡은_뒤로_미룬다() throws Exception {
		prepareCandidates();

		for (int i = 0; i < 10; i++) {
			assertThat(candidateRepository.pick(user.id(), RecSection.GENRE, 1, List.of(trackId(b))))
				.extracting(CandidateRepository.Picked::trackId).containsExactly(trackId(c));
		}
	}

	/* ========================= 피드백·반응 ========================= */

	@Test
	void 관심없어요를_보내면_추천에서_빠지고_노출은_DISMISS_다시_보내면_type만_바뀌고_취소할_수_있다() throws Exception {
		prepareCandidates();
		JsonNode forYou = data(sectionCall(user, "FOR_YOU", 20));
		long impressionId = forYou.path("items").get(0).path("impressionId").asLong();
		String target = forYou.path("items").get(0).path("track").path("appleId").asString();

		feedback(user, target, "NOT_INTERESTED", impressionId).andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForObject("SELECT action FROM recommendation_impressions WHERE id = ?",
			String.class, impressionId)).isEqualTo("DISMISS");
		assertThat(appleIds(data(sectionCall(user, "FOR_YOU", 20)))).doesNotContain(target);

		feedback(user, target, "ALREADY_KNOWN", null).andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForList("SELECT type FROM rec_feedback WHERE user_id = ? AND track_id = ?",
			String.class, user.id(), trackId(target))).containsExactly("ALREADY_KNOWN");

		mockMvc.perform(delete("/api/recommendations/feedback/{id}", target)
				.header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM rec_feedback WHERE user_id = ? AND track_id = ?",
			Integer.class, user.id(), trackId(target))).isZero();
		assertThat(appleIds(data(sectionCall(user, "FOR_YOU", 20)))).contains(target);

		feedback(user, target, "MAYBE", null).andExpect(status().isBadRequest());
	}

	@Test
	void 반응은_마지막_하나만_남고_남의_노출이면_404() throws Exception {
		prepareCandidates();
		long impressionId = data(sectionCall(user, "FOR_YOU", 1)).path("items").get(0).path("impressionId").asLong();

		action(user, impressionId, "PREVIEW").andExpect(status().isNoContent());
		action(user, impressionId, "WISHLIST").andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForObject("""
			SELECT action || ':' || (action_at IS NOT NULL) FROM recommendation_impressions WHERE id = ?""",
			String.class, impressionId)).isEqualTo("WISHLIST:true");

		action(newUser(), impressionId, "CLICK")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("IMPRESSION_NOT_FOUND"));
		action(user, impressionId, "LOVE").andExpect(status().isBadRequest());
	}

	@Test
	void 받침에_따라_과와를_고른다() {
		assertThat(KoreanJosa.pick("파란 소음", "과", "와")).isEqualTo("과");
		assertThat(KoreanJosa.pick("바다", "과", "와")).isEqualTo("와");
		assertThat(KoreanJosa.pick("Song", "과", "와")).isEqualTo("과");
	}

	/* ========================= 헬퍼 ========================= */

	private String saveTrack(String suffix) {
		String appleId = "rc" + suffix + key;
		LocalDate date = LocalDate.of(2024, 1, 1);
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범", "가수" + key, date, null, null, null, 1, true,
			List.of(), null, null, null);
		catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, "곡 " + suffix, "가수" + key, "앨범",
			180_000L, date, null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + key, "가수" + key, null, null))));
		Long trackId = trackId(appleId);
		jdbcTemplate.update("DELETE FROM track_genres WHERE track_id = ?", trackId);
		jdbcTemplate.update("INSERT INTO track_genres (track_id, genre_id, is_primary) VALUES (?, ?, true)",
			trackId, genreId);
		return appleId;
	}

	private void rate(TestUser who, String appleId, int score) throws Exception {
		mockMvc.perform(put("/api/tracks/{id}/rating", appleId).header(HttpHeaders.AUTHORIZATION, who.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"score\":" + score + "}"))
			.andExpect(status().isOk());
	}

	private ResultActions feedback(TestUser who, String appleId, String type, Long impressionId) throws Exception {
		String body = impressionId == null ? "{\"type\":\"%s\"}".formatted(type)
			: "{\"type\":\"%s\",\"impressionId\":%d}".formatted(type, impressionId);
		return mockMvc.perform(put("/api/recommendations/feedback/{id}", appleId)
			.header(HttpHeaders.AUTHORIZATION, who.bearer()).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions action(TestUser who, long impressionId, String action) throws Exception {
		return mockMvc.perform(post("/api/recommendations/impressions/{id}/action", impressionId)
			.header(HttpHeaders.AUTHORIZATION, who.bearer()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"action\":\"" + action + "\"}"));
	}

	private JsonNode home(TestUser who) throws Exception {
		return data(mockMvc.perform(get("/api/home").header(HttpHeaders.AUTHORIZATION, who.bearer()))
			.andExpect(status().isOk()));
	}

	private ResultActions sectionCall(TestUser who, String section, int size) throws Exception {
		return mockMvc.perform(get("/api/recommendations/{section}", section).param("size", "" + size)
			.header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private static JsonNode section(JsonNode home, String name) {
		for (JsonNode section : home.path("sections")) {
			if (section.path("section").asString().equals(name)) {
				return section;
			}
		}
		throw new AssertionError("섹션 없음: " + name);
	}

	private static List<String> sectionNames(JsonNode home) {
		List<String> names = new ArrayList<>();
		home.path("sections").forEach(s -> names.add(s.path("section").asString()));
		return names;
	}

	private static List<String> appleIds(JsonNode section) {
		List<String> ids = new ArrayList<>();
		section.path("items").forEach(i -> ids.add(i.path("track").path("appleId").asString()));
		return ids;
	}

	private Long trackId(String appleId) {
		return jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class, appleId);
	}
}
