package org.example.sogone.music;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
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

/**
 * 장르 API (GET /api/genres, /api/genres/{slug}, /api/genres/{slug}/tracks) 통합 테스트.
 * 다른 테스트의 곡·별점이 섞이지 않게 테스트마다 새 장르(상위·하위·비활성)를 만들어 쓴다.
 */
class GenreApiIntegrationTest extends IntegrationTestSupport {

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String key;
	private String parentSlug;
	private String childSlug;
	private Long parentId;
	private Long childId;

	@BeforeEach
	void setUp() {
		key = UUID.randomUUID().toString().substring(0, 8);
		parentSlug = "parent-" + key;
		childSlug = "child-" + key;
		parentId = insertGenre("상위 " + key, parentSlug, null, 900, true);
		childId = insertGenre("하위 " + key, childSlug, parentId, 1, true);
		insertGenre("하위 둘 " + key, "child2-" + key, parentId, 0, true);       // sort_order가 더 앞
		insertGenre("숨김 " + key, "hidden-" + key, parentId, 2, false);         // 비활성
	}

	/* ========================= 목록 ========================= */

	@Test
	void 장르_목록은_활성_장르만_하위_장르를_children에_정렬해_담는다() throws Exception {
		mockMvc.perform(get("/api/genres"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].slug", hasItem("k-pop")))   // V2 시드
			.andExpect(jsonPath("$.data[?(@.slug == '%s')].children[*].slug".formatted(parentSlug),
				contains("child2-" + key, childSlug)))
			.andExpect(jsonPath("$.data[*].slug", not(hasItem(childSlug))));   // 하위 장르는 최상위에 없음
	}

	@Test
	void 장르_표지는_이번_주_평가가_가장_많은_곡의_앨범_표지다() throws Exception {
		givenTracks();   // 이번 주 평가 수: B(5) → C(3) → A(1), C만 하위 장르에도 달림
		artwork("A", "a.jpg");
		artwork("B", "b.jpg");
		artwork("C", "c.jpg");

		expectArtwork(parentSlug, "b.jpg");
		mockMvc.perform(get("/api/genres"))
			.andExpect(jsonPath("$.data[?(@.slug == '%s')].children[?(@.slug == '%s')].artworkUrl"
				.formatted(parentSlug, childSlug), contains("c.jpg")));

		// 이 장르가 대표 장르인 곡이 먼저
		jdbcTemplate.update("UPDATE track_genres SET is_primary = true WHERE genre_id = ? AND track_id = ?",
			parentId, trackId("A"));
		expectArtwork(parentSlug, "a.jpg");
	}

	@Test
	void 장르_표지는_표지가_없거나_내려간_곡을_건너뛰고_없으면_null이다() throws Exception {
		expectArtwork(parentSlug, null);   // 곡이 없는 장르

		givenTracks();
		expectArtwork(parentSlug, null);   // 곡은 있지만 표지가 없음

		artwork("평가 없음", "unrated.jpg");
		expectArtwork(parentSlug, "unrated.jpg");   // 평가가 없는 곡이라도 표지가 있으면 사용

		artwork("B", "b.jpg");
		jdbcTemplate.update("UPDATE tracks SET available = false WHERE id = ?", trackId("B"));
		expectArtwork(parentSlug, "unrated.jpg");
	}

	@Test
	void 상위_장르_표지는_활성_하위_장르의_곡도_쓴다() throws Exception {
		linkGenre(saveTrack("하위 곡", LocalDate.of(2024, 1, 1)), childId);
		artwork("하위 곡", "child.jpg");
		expectArtwork(parentSlug, "child.jpg");

		jdbcTemplate.update("UPDATE genres SET is_active = false WHERE id = ?", childId);
		expectArtwork(parentSlug, null);
	}

	/* ========================= 상세 ========================= */

	@Test
	void 장르_상세는_상위_하위_장르와_공식_대표_태그_상위_8개를_준다() throws Exception {
		// 공식·대표 태그 9개 (use_count 1~9) + 공식 아님 + 다른 태그에 묶인 태그 + 숨긴 태그
		Long first = null;
		for (int i = 1; i <= 9; i++) {
			Long tagId = insertTag("태그" + i + key, true, null, "ACTIVE");
			insertTagStats(tagId, parentId, i);
			first = first == null ? tagId : first;
		}
		insertTagStats(insertTag("자유" + key, false, null, "ACTIVE"), parentId, 100);
		insertTagStats(insertTag("묶임" + key, true, first, "ACTIVE"), parentId, 100);
		insertTagStats(insertTag("숨김" + key, true, null, "HIDDEN"), parentId, 100);

		mockMvc.perform(get("/api/genres/{slug}", parentSlug))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.slug").value(parentSlug))
			.andExpect(jsonPath("$.data.parent").value(nullValue()))
			.andExpect(jsonPath("$.data.children[*].slug").value(contains("child2-" + key, childSlug)))
			.andExpect(jsonPath("$.data.topTags", hasSize(8)))
			.andExpect(jsonPath("$.data.topTags[0].name").value("태그9" + key))
			.andExpect(jsonPath("$.data.topTags[*].name", not(hasItem("자유" + key))))
			.andExpect(jsonPath("$.data.isFavorite").value(false));

		mockMvc.perform(get("/api/genres/{slug}", childSlug))
			.andExpect(jsonPath("$.data.parent.slug").value(parentSlug))
			.andExpect(jsonPath("$.data.children").isEmpty());
	}

	@Test
	void 로그인하면_즐겨찾는_장르인지_알려준다() throws Exception {
		String email = uniqueEmail();
		String token = data(signup(email, "IOS")).path("accessToken").asString();
		Long userId = jdbcTemplate.queryForObject("SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, email);
		jdbcTemplate.update("INSERT INTO user_favorite_genres (user_id, genre_id, sort_order) VALUES (?, ?, 0)", userId, parentId);

		mockMvc.perform(get("/api/genres/{slug}", parentSlug).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(jsonPath("$.data.isFavorite").value(true));
	}

	@Test
	void 없거나_비활성인_장르는_404() throws Exception {
		mockMvc.perform(get("/api/genres/{slug}", "none-" + key))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("GENRE_NOT_FOUND"));
		mockMvc.perform(get("/api/genres/{slug}", "hidden-" + key)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/genres/{slug}/tracks", "none-" + key)).andExpect(status().isNotFound());
	}

	/* ========================= 장르의 곡 ========================= */

	@Test
	void 장르의_곡은_정렬별로_다른_순서로_나온다() throws Exception {
		givenTracks();

		// 이번 주 평가 수: B(5) → C(3) → A(1)
		tracks("POPULAR", 0, 20)
			.andExpect(jsonPath("$.data.content[*].track.title").value(contains("B", "C", "A")))
			.andExpect(jsonPath("$.data.totalElements").value(3));
		// 평균 별점 (평가 10개 이상만): A(4.5) → B(3.0), C는 3개라 제외
		tracks("TOP_RATED", 0, 20)
			.andExpect(jsonPath("$.data.content[*].track.title").value(contains("A", "B")))
			.andExpect(jsonPath("$.data.content[0].rating.average").value(4.5))
			.andExpect(jsonPath("$.data.content[0].rating.count").value(12))
			.andExpect(jsonPath("$.data.totalElements").value(2));
		// 발매일: B(2025) → C(2024) → A(2020)
		tracks("LATEST", 0, 20)
			.andExpect(jsonPath("$.data.content[*].track.title").value(contains("B", "C", "A")));
	}

	@Test
	void 평가가_없는_곡은_나오지_않고_상위_하위에_모두_달린_곡은_한_번만_나온다() throws Exception {
		givenTracks();

		tracks("LATEST", 0, 20)
			.andExpect(jsonPath("$.data.content[*].track.title", not(hasItem("평가 없음"))))
			.andExpect(jsonPath("$.data.content[?(@.track.title == 'C')]", hasSize(1)));
	}

	@Test
	void 페이지_응답_모양과_hasNext() throws Exception {
		givenTracks();

		tracks("POPULAR", 0, 2)
			.andExpect(jsonPath("$.data.content", hasSize(2)))
			.andExpect(jsonPath("$.data.page").value(0))
			.andExpect(jsonPath("$.data.size").value(2))
			.andExpect(jsonPath("$.data.totalElements").value(3))
			.andExpect(jsonPath("$.data.hasNext").value(true));
		tracks("POPULAR", 1, 2)
			.andExpect(jsonPath("$.data.content[*].track.title").value(contains("A")))
			.andExpect(jsonPath("$.data.hasNext").value(false));
		// size는 최대 50
		tracks("POPULAR", 0, 100).andExpect(jsonPath("$.data.size").value(50));
	}

	@Test
	void 정렬_기본값은_POPULAR이고_없는_정렬이나_음수_페이지는_400() throws Exception {
		givenTracks();

		mockMvc.perform(get("/api/genres/{slug}/tracks", parentSlug))
			.andExpect(jsonPath("$.data.content[*].track.title").value(contains("B", "C", "A")));
		mockMvc.perform(get("/api/genres/{slug}/tracks", parentSlug).param("sort", "WRONG"))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/genres/{slug}/tracks", parentSlug).param("page", "-1"))
			.andExpect(status().isBadRequest());
	}

	/* ========================= 헬퍼 ========================= */

	private org.springframework.test.web.servlet.ResultActions tracks(String sort, int page, int size) throws Exception {
		return mockMvc.perform(get("/api/genres/{slug}/tracks", parentSlug)
			.param("sort", sort).param("page", String.valueOf(page)).param("size", String.valueOf(size)));
	}

	/**
	 * A: 상위 장르, 평가 12개 합 108(평균 4.5), 이번 주 1, 2020년
	 * B: 상위 장르, 평가 15개 합 90(평균 3.0), 이번 주 5, 2025년
	 * C: 하위 장르 + 상위 장르, 평가 3개 합 30(평균 5.0), 이번 주 3, 2024년
	 * 평가 없음: 상위 장르, 통계 없음
	 */
	private void givenTracks() {
		Long a = saveTrack("A", LocalDate.of(2020, 1, 1));
		Long b = saveTrack("B", LocalDate.of(2025, 1, 1));
		Long c = saveTrack("C", LocalDate.of(2024, 1, 1));
		Long unrated = saveTrack("평가 없음", LocalDate.of(2026, 1, 1));

		linkGenre(a, parentId);
		linkGenre(b, parentId);
		linkGenre(c, childId);
		linkGenre(c, parentId);
		linkGenre(unrated, parentId);

		stats(a, 12, 108, 1);
		stats(b, 15, 90, 5);
		stats(c, 3, 30, 3);
	}

	private Long saveTrack(String title, LocalDate releaseDate) {
		String id = title.hashCode() + "-" + key;
		CatalogAlbum album = new CatalogAlbum("AL" + id, "앨범 " + title, "가수", releaseDate, null, null, null, 1, true,
			List.of(), null, null, null);
		return catalogUpsertService.trackUpsert(new CatalogTrack(id, null, title, "가수", "앨범 " + title, 180_000L,
			releaseDate, null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + key, "가수", null, null))));
	}

	private void expectArtwork(String slug, String expected) throws Exception {
		mockMvc.perform(get("/api/genres"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[?(@.slug == '%s')].artworkUrl".formatted(slug), contains(equalTo(expected))));
	}

	private Long trackId(String title) {
		return jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class,
			title.hashCode() + "-" + key);
	}

	private void artwork(String title, String url) {
		jdbcTemplate.update("UPDATE albums SET artwork_url = ? WHERE id = (SELECT album_id FROM tracks WHERE id = ?)",
			url, trackId(title));
	}

	private Long insertGenre(String name, String slug, Long parent, int sortOrder, boolean active) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO genres (name, slug, parent_id, sort_order, is_active) VALUES (?, ?, ?, ?, ?) RETURNING id
			""", Long.class, name, slug, parent, sortOrder, active);
	}

	private void linkGenre(Long trackId, Long genreId) {
		jdbcTemplate.update("INSERT INTO track_genres (track_id, genre_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
			trackId, genreId);
	}

	private void stats(Long trackId, int count, int sum, int weeklyCount) {
		jdbcTemplate.update("INSERT INTO track_stats (track_id, rating_count, rating_sum) VALUES (?, ?, ?)",
			trackId, count, sum);
		jdbcTemplate.update("INSERT INTO track_weekly_stats (track_id, rating_count, rating_sum) VALUES (?, ?, ?)",
			trackId, weeklyCount, weeklyCount * 8);
	}

	private Long insertTag(String name, boolean official, Long canonicalId, String status) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO tags (name, is_official, canonical_tag_id, status) VALUES (?, ?, ?, ?) RETURNING id
			""", Long.class, name, official, canonicalId, status);
	}

	private void insertTagStats(Long tagId, Long genreId, int useCount) {
		jdbcTemplate.update("""
			INSERT INTO tag_stats (tag_id, genre_id, use_count, last_used_at) VALUES (?, ?, ?, now())
			""", tagId, genreId, useCount);
	}
}
