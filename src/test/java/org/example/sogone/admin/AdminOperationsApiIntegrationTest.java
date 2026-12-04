package org.example.sogone.admin;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.example.sogone.external.appleMusic.AppleMusicClient;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import tools.jackson.databind.JsonNode;

/** 운영자 태그·곡 정보 오류·온보딩 아티스트·대시보드 (API 문서 16-1, 16-7 ~ 16-10) */
class AdminOperationsApiIntegrationTest extends IntegrationTestSupport {
	@MockitoBean
	AppleMusicClient appleMusicClient;

	@Autowired
	private CatalogUpsertService catalogUpsertService;

	private TestUser admin;
	private TestUser user;
	private String key;

	@BeforeEach
	void setUp() throws Exception {
		admin = newAdmin();
		user = newUser();
		key = UUID.randomUUID().toString().substring(0, 8);
	}

	/* ========================= 태그 ========================= */

	@Test
	void 사용자_30명_이상인_자유_태그가_승격_후보이고_승격하면_만든_사람에게_알림() throws Exception {
		Long genreId = newGenre();
		Long tagId = tag("후보" + key, false, user.id());
		Long small = tag("소수" + key, false, user.id());
		stats(tagId, null, 9_999, 40);
		stats(tagId, genreId, 50, 40);
		stats(small, null, 10, 29);

		JsonNode candidates = data(as(admin, get("/api/admin/tags/candidates").param("size", "50"))
			.andExpect(status().isOk())).path("content");
		JsonNode candidate = find(candidates, "tagId", tagId);
		assertThat(candidate.path("userCount").asInt()).isEqualTo(40);
		assertThat(candidate.path("topGenres").get(0).asString()).startsWith("장르");
		assertThat(candidate.path("createdBy").path("userId").asLong()).isEqualTo(user.id());
		assertThat(candidates.findValuesAsString("tagId")).doesNotContain(small.toString());

		as(admin, post("/api/admin/tags/{id}/promote", tagId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"category\":\"SITUATION\",\"showInChips\":false}")).andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForObject("""
			SELECT is_official || ':' || category || ':' || show_in_chips || ':' || (promoted_at IS NOT NULL)
			FROM tags WHERE id = ?""", String.class, tagId)).isEqualTo("true:SITUATION:false:true");
		assertThat(notifications(user, "TAG_PROMOTED")).isEqualTo(1);
		assertThat(lastAudit("TAG", tagId)).isEqualTo("TAG_PROMOTE");

		// 이미 공식이면 분류만 바뀌고 알림은 다시 가지 않는다
		as(admin, post("/api/admin/tags/{id}/promote", tagId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"category\":\"MOOD\"}")).andExpect(status().isNoContent());
		assertThat(notifications(user, "TAG_PROMOTED")).isEqualTo(1);
		as(admin, post("/api/admin/tags/{id}/promote", tagId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"category\":\"WHATEVER\"}")).andExpect(status().isBadRequest());
		as(admin, post("/api/admin/tags/{id}/promote", Long.MAX_VALUE).contentType(MediaType.APPLICATION_JSON)
			.content("{\"category\":\"MOOD\"}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("TAG_NOT_FOUND"));
	}

	@Test
	void 띄어쓰기만_다른_태그를_묶기_제안하고_묶기는_한_단계만() throws Exception {
		Long canonical = tag("비오는날" + key, true, null);
		Long spaced = tag("비 오는 날" + key, false, user.id());
		Long other = tag("다른" + key, false, user.id());

		JsonNode suggestion = find(data(as(admin, get("/api/admin/tags/merge-suggestions"))
			.andExpect(status().isOk())), "tag.id", spaced);
		assertThat(suggestion.path("suggestedCanonical").path("id").asLong()).isEqualTo(canonical);

		merge(spaced, canonical).andExpect(status().isNoContent());
		assertThat(canonicalOf(spaced)).isEqualTo(canonical);
		// 묶인 태그를 대표로 쓰거나, 다른 태그가 묶인 태그를 또 묶을 수 없다
		merge(other, spaced).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("CHAINED_MERGE"));
		merge(canonical, other).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("CHAINED_MERGE"));
		merge(other, other).andExpect(status().isBadRequest());

		JsonNode found = data(as(admin, get("/api/admin/tags").param("q", "비 오는 날" + key)));
		assertThat(found.path("content").get(0).path("canonicalTag").path("id").asLong()).isEqualTo(canonical);

		as(admin, post("/api/admin/tags/{id}/unmerge", spaced)).andExpect(status().isNoContent());
		assertThat(canonicalOf(spaced)).isNull();
		as(admin, post("/api/admin/tags/{id}/unmerge", spaced)).andExpect(status().isBadRequest());
		assertThat(jdbcTemplate.queryForList(
			"SELECT action FROM admin_audit_logs WHERE target_type = 'TAG' AND target_id = ? ORDER BY id",
			String.class, spaced)).containsExactly("TAG_MERGE", "TAG_UNMERGE");
	}

	@Test
	void 태그_검색과_상태_변경() throws Exception {
		Long tagId = tag("숨길" + key, true, null);
		as(admin, put("/api/admin/tags/{id}/status", tagId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\":\"HIDDEN\"}")).andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM tags WHERE id = ?", String.class, tagId))
			.isEqualTo("HIDDEN");
		assertThat(lastAudit("TAG", tagId)).isEqualTo("TAG_HIDE");

		JsonNode hidden = data(as(admin, get("/api/admin/tags").param("q", key).param("official", "true")
			.param("status", "HIDDEN")));
		assertThat(hidden.path("content").findValuesAsString("tagId")).containsExactly(tagId.toString());
		assertThat(data(as(admin, get("/api/admin/tags").param("q", key).param("status", "ACTIVE")))
			.path("totalElements").asLong()).isZero();

		as(admin, put("/api/admin/tags/{id}/status", tagId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\":\"GONE\"}")).andExpect(status().isBadRequest());
		as(user, get("/api/admin/tags")).andExpect(status().isForbidden());
	}

	/* ========================= 곡 정보 오류 ========================= */

	@Test
	void 곡_오류는_곡별로_묶이고_FIXED면_신고자에게_알림_resync면_다시_받는다() throws Exception {
		Long trackId = saveTrack("원래 제목");
		TestUser other = newUser();
		trackError(user, trackId, "WRONG_LINK", "MELON", "리마스터가 열려요");
		trackError(other, trackId, "WRONG_LINK", "MELON", null);
		trackError(other, trackId, "WRONG_TITLE", null, null);

		JsonNode group = find(data(as(admin, get("/api/admin/track-errors").param("size", "50"))
			.andExpect(status().isOk())).path("content"), "track.id", trackId);
		assertThat(group.path("reportCount").asInt()).isEqualTo(3);
		assertThat(group.path("errorTypes").path("WRONG_LINK").asInt()).isEqualTo(2);
		assertThat(group.path("errorTypes").path("WRONG_TITLE").asInt()).isEqualTo(1);
		assertThat(group.path("services").path("MELON").asInt()).isEqualTo(2);
		assertThat(group.path("memos").get(0).asString()).isEqualTo("리마스터가 열려요");

		String appleId = jdbcTemplate.queryForObject("SELECT apple_id FROM tracks WHERE id = ?", String.class, trackId);
		given(appleMusicClient.getTrack(appleId)).willReturn(Optional.of(catalogTrack(appleId, "고친 제목")));

		JsonNode result = data(resolveError(trackId, "{\"status\":\"FIXED\",\"memo\":\"링크 수정\",\"resync\":true}")
			.andExpect(status().isOk()));
		assertThat(result.path("handledReports").asInt()).isEqualTo(3);
		assertThat(result.path("resynced").asBoolean()).isTrue();
		assertThat(jdbcTemplate.queryForObject("SELECT title FROM tracks WHERE id = ?", String.class, trackId))
			.isEqualTo("고친 제목");
		assertThat(jdbcTemplate.queryForList("""
			SELECT DISTINCT status || ':' || (handled_by = ?) FROM track_error_reports WHERE track_id = ?""",
			String.class, admin.id(), trackId)).containsExactly("FIXED:true");
		assertThat(notifications(user, "TRACK_ERROR_FIXED")).isEqualTo(1);
		assertThat(notifications(other, "TRACK_ERROR_FIXED")).isEqualTo(1);   // 신고 2건이어도 한 번
		assertThat(lastAudit("TRACK", trackId)).isEqualTo("TRACK_ERROR_RESOLVE");

		JsonNode done = data(as(admin, get("/api/admin/track-errors").param("status", "DONE").param("size", "50")));
		assertThat(find(done.path("content"), "track.id", trackId).path("reportCount").asInt()).isEqualTo(3);

		resolveError(trackId, "{\"status\":\"REJECTED\"}")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("ALREADY_HANDLED"));
		resolveError(Long.MAX_VALUE, "{\"status\":\"FIXED\"}").andExpect(status().isNotFound());
		resolveError(trackId, "{\"status\":\"MAYBE\"}").andExpect(status().isBadRequest());
	}

	@Test
	void REJECTED면_알림이_없다() throws Exception {
		Long trackId = saveTrack("제목");
		trackError(user, trackId, "WRONG_ARTIST", null, null);
		resolveError(trackId, "{\"status\":\"REJECTED\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.resynced").value(false));
		assertThat(notifications(user, "TRACK_ERROR_FIXED")).isZero();
	}

	/* ========================= 온보딩 아티스트 ========================= */

	@Test
	void 온보딩_아티스트를_통째로_저장하고_선택률을_보여_준다() throws Exception {
		Long genreId = newGenre();
		Long first = artist(genreId, "AR1" + key);
		artist(genreId, "AR2" + key);
		jdbcTemplate.update("INSERT INTO user_favorite_genres (user_id, genre_id, sort_order) VALUES (?, ?, 1)",
			user.id(), genreId);
		TestUser other = newUser();
		jdbcTemplate.update("INSERT INTO user_favorite_genres (user_id, genre_id, sort_order) VALUES (?, ?, 1)",
			other.id(), genreId);
		jdbcTemplate.update("INSERT INTO artist_follows (user_id, artist_id, source) VALUES (?, ?, 'ONBOARDING')",
			user.id(), first);

		JsonNode saved = data(updateArtists(genreId, """
			{"artists":[{"appleId":"AR2%s","isActive":false},{"appleId":"AR1%s","isActive":true}]}
			""".formatted(key, key)).andExpect(status().isOk()));
		assertThat(saved.path("genre").path("id").asLong()).isEqualTo(genreId);
		JsonNode artists = saved.path("artists");
		assertThat(artists.findValuesAsString("appleId")).containsExactly("AR2" + key, "AR1" + key);
		assertThat(artists.get(0).path("isActive").asBoolean()).isFalse();
		assertThat(artists.get(1).path("sortOrder").asInt()).isEqualTo(2);
		assertThat(artists.get(1).path("pickRate").asDouble()).isEqualTo(0.5);
		assertThat(lastAudit("GENRE", genreId)).isEqualTo("ONBOARDING_ARTIST_UPDATE");

		JsonNode read = data(as(admin, get("/api/admin/onboarding-artists").param("genreId", genreId.toString()))
			.andExpect(status().isOk()));
		assertThat(read.path("artists").size()).isEqualTo(2);

		// DB에 없고 Apple에도 없으면 404, 활성 13명이면 400, 같은 아티스트 두 번이면 400
		updateArtists(genreId, "{\"artists\":[{\"appleId\":\"NONE" + key + "\",\"isActive\":true}]}")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("ARTIST_NOT_FOUND"));
		StringBuilder many = new StringBuilder("{\"artists\":[");
		for (int i = 0; i < 13; i++) {
			many.append(i == 0 ? "" : ",").append("{\"appleId\":\"X").append(i).append("\",\"isActive\":true}");
		}
		updateArtists(genreId, many.append("]}").toString())
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("TOO_MANY_ARTISTS"));
		updateArtists(genreId, """
			{"artists":[{"appleId":"AR1%s","isActive":true},{"appleId":"AR1%s","isActive":false}]}
			""".formatted(key, key)).andExpect(status().isBadRequest());
		as(admin, get("/api/admin/onboarding-artists").param("genreId", String.valueOf(Long.MAX_VALUE)))
			.andExpect(status().isNotFound());
	}

	/* ========================= 대시보드·Apple 통계 ========================= */

	@Test
	void 대시보드는_대기_수와_오래_기다린_순_대기열_오늘_Apple_요약() throws Exception {
		Long postId = jdbcTemplate.queryForObject("""
			INSERT INTO posts (user_id, type, genre_id, title, body)
			VALUES (?, 'TALK', (SELECT id FROM genres ORDER BY id LIMIT 1), '제목', '본문') RETURNING id""",
			Long.class, user.id());
		jdbcTemplate.update("""
			INSERT INTO reports (reporter_id, target_type, target_id, reason, created_at)
			VALUES (?, 'POST', ?, 'SPAM', '2000-01-01T00:00:00Z')""", admin.id(), postId);
		Long trackId = saveTrack("늦은 오후");
		jdbcTemplate.update("""
			INSERT INTO track_error_reports (user_id, track_id, error_type, created_at)
			VALUES (?, ?, 'WRONG_LINK', '2000-01-02T00:00:00Z')""", user.id(), trackId);
		jdbcTemplate.update("""
			INSERT INTO apple_api_daily_stats (stat_date, purpose, call_count, cache_hit_count)
			VALUES ((now() AT TIME ZONE 'Asia/Seoul')::date, 'TEST_' || ?, 0, 0)
			ON CONFLICT DO NOTHING""", key);

		JsonNode dashboard = data(as(admin, get("/api/admin/dashboard")).andExpect(status().isOk()));
		JsonNode counts = dashboard.path("counts");
		assertThat(counts.path("pendingReportTargets").asLong()).isPositive();
		assertThat(counts.path("pendingTrackErrors").asLong()).isPositive();
		assertThat(counts.has("tagPromotionCandidates")).isTrue();
		assertThat(counts.has("restrictedUsers")).isTrue();
		assertThat(counts.has("pendingPermanentApprovals")).isTrue();

		JsonNode queue = dashboard.path("queue");
		JsonNode report = queue.get(0);
		assertThat(report.path("kind").asString()).isEqualTo("REPORT");
		assertThat(report.path("targetId").asLong()).isEqualTo(postId);
		assertThat(report.path("summary").asString()).isEqualTo("글 · 신고 1건 · SPAM");
		assertThat(report.path("overdue").asBoolean()).isTrue();
		JsonNode error = queue.get(1);
		assertThat(error.path("kind").asString()).isEqualTo("TRACK_ERROR");
		assertThat(error.path("trackId").asLong()).isEqualTo(trackId);
		assertThat(error.path("summary").asString()).isEqualTo("늦은 오후 · WRONG_LINK 1건");
		for (JsonNode item : queue) {
			if (Instant.parse(item.path("waitingSince").asString()).isAfter(Instant.now().minusSeconds(3600))) {
				assertThat(item.path("overdue").asBoolean()).isFalse();
			}
		}
		assertThat(dashboard.path("appleApiToday").has("cacheHitRate")).isTrue();
	}

	@Test
	void Apple_API_통계는_일별_용도별() throws Exception {
		jdbcTemplate.update("""
			INSERT INTO apple_api_daily_stats (stat_date, purpose, call_count, cache_hit_count, error_429_count,
			                                   avg_latency_ms)
			VALUES ('2001-03-02', 'SEARCH', 920, 3100, 1, 180), ('2001-03-01', 'SEARCH', 10, 0, 0, 90)
			ON CONFLICT DO NOTHING""");
		JsonNode rows = data(as(admin, get("/api/admin/system/apple-api").param("from", "2001-03-01")
			.param("to", "2001-03-02")).andExpect(status().isOk()));
		assertThat(rows.size()).isEqualTo(2);
		assertThat(rows.get(0).path("date").asString()).isEqualTo("2001-03-02");
		assertThat(rows.get(0).path("callCount").asInt()).isEqualTo(920);
		assertThat(rows.get(0).path("cacheHitCount").asInt()).isEqualTo(3100);
		assertThat(rows.get(0).path("avgLatencyMs").asInt()).isEqualTo(180);

		as(admin, get("/api/admin/system/apple-api").param("from", "2001-03-02").param("to", "2001-03-01"))
			.andExpect(status().isBadRequest());
		as(admin, get("/api/admin/system/apple-api").param("from", "2001-01-01").param("to", "2001-12-31"))
			.andExpect(status().isBadRequest());
	}

	/* ========================= helpers ========================= */

	private ResultActions as(TestUser who, MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private ResultActions merge(Long tagId, Long canonicalId) throws Exception {
		return as(admin, post("/api/admin/tags/{id}/merge", tagId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"canonicalTagId\":" + canonicalId + "}"));
	}

	private ResultActions resolveError(Long trackId, String body) throws Exception {
		return as(admin, post("/api/admin/track-errors/tracks/{id}/resolve", trackId)
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions updateArtists(Long genreId, String body) throws Exception {
		return as(admin, put("/api/admin/onboarding-artists/{id}", genreId).contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	/** path가 a.b 꼴이면 중첩 필드 */
	private static JsonNode find(JsonNode array, String path, Long id) {
		for (JsonNode node : array) {
			JsonNode value = node;
			for (String part : path.split("\\.")) {
				value = value.path(part);
			}
			if (value.asLong() == id) {
				return node;
			}
		}
		throw new AssertionError(path + "=" + id + " 없음: " + array);
	}

	private Long newGenre() {
		return jdbcTemplate.queryForObject(
			"INSERT INTO genres (name, slug, sort_order) VALUES (?, ?, 999) RETURNING id", Long.class,
			"장르" + key, "g-" + key);
	}

	private Long tag(String name, boolean official, Long creatorId) {
		return jdbcTemplate.queryForObject(
			"INSERT INTO tags (name, is_official, category, user_id) VALUES (?, ?, ?, ?) RETURNING id", Long.class,
			name, official, official ? "MOOD" : null, creatorId);
	}

	private void stats(Long tagId, Long genreId, int useCount, int userCount) {
		jdbcTemplate.update("""
			INSERT INTO tag_stats (tag_id, genre_id, use_count, user_count, last_used_at) VALUES (?, ?, ?, ?, now())""",
			tagId, genreId, useCount, userCount);
	}

	private Long canonicalOf(Long tagId) {
		return jdbcTemplate.queryForObject("SELECT canonical_tag_id FROM tags WHERE id = ?", Long.class, tagId);
	}

	private Long artist(Long genreId, String appleId) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO artists (primary_genre_id, apple_id, name, synced_at) VALUES (?, ?, ?, now()) RETURNING id""",
			Long.class, genreId, appleId, "가수 " + appleId);
	}

	private Long saveTrack(String title) {
		String appleId = "ae" + UUID.randomUUID().toString().substring(0, 8);
		return catalogUpsertService.trackUpsert(catalogTrack(appleId, title));
	}

	private CatalogTrack catalogTrack(String appleId, String title) {
		LocalDate date = LocalDate.of(2024, 1, 1);
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범", "가수", date, null, null, null, 1, true,
			List.of(), null, null, null);
		return new CatalogTrack(appleId, null, title, "가수", "앨범", 180_000L, date, null, null, 1, 1, List.of(), null,
			null, null, null, true, album, List.of(new CatalogArtist("AR" + appleId, "가수", null, null)));
	}

	private void trackError(TestUser who, Long trackId, String type, String service, String memo) {
		jdbcTemplate.update(
			"INSERT INTO track_error_reports (user_id, track_id, error_type, service, memo) VALUES (?, ?, ?, ?, ?)",
			who.id(), trackId, type, service, memo);
	}

	private int notifications(TestUser who, String type) {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND type = ?",
			Integer.class, who.id(), type);
	}

	private String lastAudit(String targetType, Long targetId) {
		return jdbcTemplate.queryForObject("""
			SELECT action FROM admin_audit_logs WHERE target_type = ? AND target_id = ? ORDER BY id DESC LIMIT 1""",
			String.class, targetType, targetId);
	}
}
