package org.example.sogone.tag;

import static org.hamcrest.Matchers.*;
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

/** 태그 추천 칩·자동완성·태그의 곡 (API 문서 7-1, 7-3) */
class TagQueryApiIntegrationTest extends IntegrationTestSupport {

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private TestUser me;
	private String key;
	private Long genreId;
	private Long trackId;
	private String trackAppleId;

	@BeforeEach
	void setUp() throws Exception {
		me = newUser();
		key = UUID.randomUUID().toString().substring(0, 6);
		// 다른 테스트와 통계가 섞이지 않게 이 테스트 전용 장르를 곡의 대표 장르로 둔다
		genreId = jdbcTemplate.queryForObject("INSERT INTO genres (name, slug, sort_order) VALUES (?, ?, 1) RETURNING id",
			Long.class, "태그장르" + key, "tag-genre-" + key);
		trackAppleId = "TQ-" + key;
		trackId = saveTrack(trackAppleId);
	}

	/* ========================= 추천 칩 ========================= */

	@Test
	void 칩은_곡_인기_태그_장르_인기_태그_내_태그_순서로_채운다() throws Exception {
		Long onTrack1 = officialTag("곡1"), onTrack2 = officialTag("곡2"), inGenre = officialTag("장르"), mine = officialTag("내것");
		Long free = tag("자유", false, null, "ACTIVE");
		Long hidden = tag("숨김", true, null, "HIDDEN");
		Long merged = tag("묶임", false, onTrack2, "ACTIVE");   // 곡2로 묶인 자유 태그

		TestUser a = newUser(), b = newUser(), c = newUser();
		trackTag(a, trackId, onTrack1);
		trackTag(b, trackId, onTrack1);
		trackTag(c, trackId, merged);      // 묶인 태그는 대표 태그(곡2)로 센다
		trackTag(a, trackId, free);        // 자유 태그는 칩에 안 나온다
		trackTag(b, trackId, hidden);      // 숨긴 태그도 안 나온다
		jdbcTemplate.update("INSERT INTO tag_stats (tag_id, genre_id, use_count, last_used_at) VALUES (?, ?, 50, now())",
			inGenre, genreId);
		Long otherTrack = saveTrack("TQ2-" + key);
		trackTag(me, otherTrack, mine);

		suggestions(me, trackAppleId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[0:4].id").value(contains(onTrack1.intValue(), onTrack2.intValue(),
				inGenre.intValue(), mine.intValue())))
			// 남은 자리는 공식 태그로 채우고, 앞에 나온 태그는 다시 나오지 않는다
			.andExpect(jsonPath("$.data", hasSize(greaterThan(4))))
			.andExpect(jsonPath("$.data[4:].id", not(hasItem(onTrack1.intValue()))))
			.andExpect(jsonPath("$.data[4:].id", not(hasItem(mine.intValue()))))
			.andExpect(jsonPath("$.data[*].id", not(hasItem(free.intValue()))))
			.andExpect(jsonPath("$.data[*].id", not(hasItem(hidden.intValue()))))
			.andExpect(jsonPath("$.data[0].category").value("MOOD"));
	}

	@Test
	void 기록이_없어도_공식_태그를_사용_많은_순으로_준다() throws Exception {
		Long second = officialTag("공식나"), first = officialTag("공식가"), merged = tag("공식묶임" + key, false, first, "ACTIVE");
		Long hidden = tag("공식숨김" + key, true, null, "HIDDEN"), notInChips = officialTag("칩제외");
		jdbcTemplate.update("UPDATE tags SET show_in_chips = false WHERE id = ?", notInChips);
		List<Long> tagIds = List.of(first, second, merged, hidden, notInChips);
		stats(second, 1_000_000);
		stats(first, 999_999);
		stats(merged, 10);            // 묶인 태그의 사용 수를 더하면 first가 더 많다
		stats(hidden, 5_000_000);
		stats(notInChips, 5_000_000);
		try {
			for (String appleId : new String[] {trackAppleId, "unknown-" + key, null}) {
				suggestions(me, appleId)
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.data[0:2].id").value(contains(first.intValue(), second.intValue())))
					.andExpect(jsonPath("$.data", hasSize(allOf(greaterThan(2), lessThanOrEqualTo(30)))))
					.andExpect(jsonPath("$.data[*].id", not(hasItem(hidden.intValue()))))
					.andExpect(jsonPath("$.data[*].id", not(hasItem(notInChips.intValue()))));
			}
		} finally {
			// 통계가 커서 다른 테스트의 순서에 끼어들지 않게 지운다
			tagIds.forEach(id -> jdbcTemplate.update("DELETE FROM tag_stats WHERE tag_id = ?", id));
		}
	}

	@Test
	void 칩은_최대_30개이고_DB에_없는_곡이면_내_태그가_먼저_나온다() throws Exception {
		Long otherTrack = saveTrack("TQ3-" + key);
		List<Integer> mine = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			Long tagId = officialTag("많은" + i);
			trackTag(me, otherTrack, tagId);
			mine.add(tagId.intValue());
		}
		suggestions(me, "unknown-" + key)
			.andExpect(jsonPath("$.data", hasSize(30)))
			.andExpect(jsonPath("$.data[0:10].id").value(containsInAnyOrder(mine.toArray())));
	}

	/* ========================= 자동완성 ========================= */

	@Test
	void 자동완성은_앞부분_일치_사용_많은_순이고_묶인_태그는_대표_태그로_준다() throws Exception {
		Long popular = tag("자동가" + key, false, null, "ACTIVE");
		Long less = tag("자동나" + key, true, null, "ACTIVE");
		Long canonical = tag("대표" + key, true, null, "ACTIVE");
		tag("자동다" + key, false, canonical, "ACTIVE");   // 묶인 태그 → 대표 태그로
		tag("자동라" + key, true, null, "HIDDEN");           // 숨긴 태그는 안 나온다
		stats(popular, 30);
		stats(less, 10);

		mockMvc.perform(get("/api/tags/autocomplete").param("q", "  자동").header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].name", hasItems("자동가" + key, "자동나" + key, "대표" + key)))
			.andExpect(jsonPath("$.data[*].name", not(hasItem("자동라" + key))))
			.andExpect(jsonPath("$.data[*].name", not(hasItem("자동다" + key))));
	}

	/* ========================= 태그의 곡 ========================= */

	@Test
	void 태그의_곡은_묶인_태그까지_모아_단_사람_수_순서로_준다() throws Exception {
		Long canonical = officialTag("대표곡");
		Long merged = tag("묶인곡", false, canonical, "ACTIVE");
		Long second = saveTrack("TQ4-" + key);
		TestUser a = newUser(), b = newUser();
		trackTag(a, trackId, canonical);
		trackTag(b, trackId, merged);      // 같은 곡에 묶인 태그 → 2명
		trackTag(a, second, canonical);    // 1명

		mockMvc.perform(get("/api/tags/{id}/tracks", canonical))   // 공개
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[*].track.appleId").value(contains(trackAppleId, "TQ4-" + key)))
			.andExpect(jsonPath("$.data.content[0].tagCount").value(2))
			.andExpect(jsonPath("$.data.content[0].rating.count").value(0))
			.andExpect(jsonPath("$.data.totalElements").value(2));
	}

	@Test
	void 태그_하나를_이름과_분류로_준다() throws Exception {
		TestUser me = newUser();
		mockMvc.perform(get("/api/tags/{id}", officialTag("하나")).header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.name").value("하나" + key))
			.andExpect(jsonPath("$.data.category").value("MOOD"));
		mockMvc.perform(get("/api/tags/{id}", tag("숨김3", true, null, "HIDDEN"))
				.header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isNotFound()).andExpect(jsonPath("$.data.code").value("TAG_NOT_FOUND"));
	}

	@Test
	void 없거나_숨긴_태그는_404() throws Exception {
		mockMvc.perform(get("/api/tags/{id}/tracks", 999_999_999L))
			.andExpect(status().isNotFound()).andExpect(jsonPath("$.data.code").value("TAG_NOT_FOUND"));
		mockMvc.perform(get("/api/tags/{id}/tracks", tag("숨김2", true, null, "HIDDEN"))).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/tags/suggestions")).andExpect(status().isUnauthorized());
	}

	/* ========================= 헬퍼 ========================= */

	private org.springframework.test.web.servlet.ResultActions suggestions(TestUser who, String appleId) throws Exception {
		var request = get("/api/tags/suggestions").header(HttpHeaders.AUTHORIZATION, who.bearer());
		return mockMvc.perform(appleId == null ? request : request.param("trackAppleId", appleId));
	}

	private Long officialTag(String name) {
		return tag(name + key, true, null, "ACTIVE");
	}

	private Long tag(String name, boolean official, Long canonicalId, String status) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO tags (name, is_official, category, canonical_tag_id, status) VALUES (?, ?, ?, ?, ?) RETURNING id
			""", Long.class, name, official, official ? "MOOD" : null, canonicalId, status);
	}

	private void stats(Long tagId, int uses) {
		jdbcTemplate.update("INSERT INTO tag_stats (tag_id, genre_id, use_count, last_used_at) VALUES (?, NULL, ?, now())",
			tagId, uses);
	}

	private void trackTag(TestUser who, Long track, Long tagId) {
		jdbcTemplate.update("INSERT INTO track_tags (user_id, track_id, tag_id) VALUES (?, ?, ?)", who.id(), track, tagId);
	}

	private Long saveTrack(String appleId) {
		CatalogAlbum album = new CatalogAlbum("AL-" + appleId, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null, null,
			1, true, List.of(), null, null, null);
		Long id = catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, "곡 " + appleId, "가수", "앨범", 1L,
			LocalDate.of(2025, 1, 1), null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR-" + key, "가수", null, null))));
		jdbcTemplate.update("DELETE FROM track_genres WHERE track_id = ?", id);
		jdbcTemplate.update("INSERT INTO track_genres (track_id, genre_id, is_primary) VALUES (?, ?, true)", id, genreId);
		return id;
	}
}
