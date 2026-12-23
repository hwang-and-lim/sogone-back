package org.example.sogone.collection;

import static org.assertj.core.api.Assertions.*;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 컬렉션 만들기·수정·삭제, 곡 담기·빼기·순서, 상세, 내 컬렉션, 탐색, 사용자 컬렉션 통합 테스트.
 * 곡은 테스트마다 새로 저장해 Apple을 부르지 않는다
 */
class CollectionApiIntegrationTest extends IntegrationTestSupport {

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String key;
	private String a;
	private String b;
	private String c;
	private TestUser owner;

	@BeforeEach
	void setUp() throws Exception {
		key = UUID.randomUUID().toString().substring(0, 8);
		a = saveTrack("CA" + key, "가");
		b = saveTrack("CB" + key, "나");
		c = saveTrack("CC" + key, "다");
		owner = newUser();
	}

	/* ========================= 만들기·수정·삭제 ========================= */

	@Test
	void 첫_곡과_함께_만들면_201_상세가_오고_공개가_기본() throws Exception {
		Long trackId = jdbcTemplate.queryForObject("SELECT id FROM tracks WHERE apple_id = ?", Long.class, a);
		jdbcTemplate.update("INSERT INTO track_ratings (user_id, track_id, score) VALUES (?, ?, 9)", owner.id(), trackId);

		perform(post("/api/collections"), owner, """
			{"title":" 비 오는 날 ","description":"창문 열고","firstTrackAppleId":"%s"}
			""".formatted(a))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.title").value("비 오는 날"))
			.andExpect(jsonPath("$.data.isPublic").value(true))
			.andExpect(jsonPath("$.data.isMine").value(true))
			.andExpect(jsonPath("$.data.itemCount").value(1))
			.andExpect(jsonPath("$.data.items", hasSize(1)))
			.andExpect(jsonPath("$.data.items[0].position").value(1))
			.andExpect(jsonPath("$.data.items[0].track.appleId").value(a))
			.andExpect(jsonPath("$.data.items[0].myScore").value(9))
			.andExpect(jsonPath("$.data.items[0].rating.count").isNumber());
	}

	@Test
	void 한_사람당_100개를_넘으면_400_COLLECTION_LIMIT() throws Exception {
		jdbcTemplate.update("""
			INSERT INTO collections (user_id, title) SELECT ?, 'c' || g FROM generate_series(1, 100) g
			""", owner.id());

		perform(post("/api/collections"), owner, "{\"title\":\"101번째\"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("COLLECTION_LIMIT"));
	}

	@Test
	void 수정은_보낸_필드만_남의_것은_403_삭제하면_404() throws Exception {
		Long id = create(owner, "처음", null);

		perform(patch("/api/collections/{id}", id), owner, "{\"isPublic\":false}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.title").value("처음"))
			.andExpect(jsonPath("$.data.isPublic").value(false));
		TestUser other = newUser();
		perform(patch("/api/collections/{id}", id), other, "{\"title\":\"남이\"}")
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.data.code").value("FORBIDDEN"));
		mockMvc.perform(delete("/api/collections/{id}", id).header(HttpHeaders.AUTHORIZATION, other.bearer()))
			.andExpect(status().isForbidden());

		mockMvc.perform(delete("/api/collections/{id}", id).header(HttpHeaders.AUTHORIZATION, owner.bearer()))
			.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/collections/{id}", id).header(HttpHeaders.AUTHORIZATION, owner.bearer()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("COLLECTION_NOT_FOUND"));
	}

	@Test
	void 비공개_컬렉션은_본인만_볼_수_있다() throws Exception {
		Long id = create(owner, "비밀", false);

		mockMvc.perform(get("/api/collections/{id}", id)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/collections/{id}", id).header(HttpHeaders.AUTHORIZATION, newUser().bearer()))
			.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/collections/{id}", id).header(HttpHeaders.AUTHORIZATION, owner.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.isPublic").value(false));
	}

	/* ========================= 곡 담기·빼기·순서 ========================= */

	@Test
	void 담으면_맨_뒤로_가고_중복은_409_빼면_뒤_곡이_당겨진다() throws Exception {
		Long id = create(owner, "담기", null);
		addItem(id, a).andExpect(status().isCreated());
		addItem(id, b).andExpect(status().isCreated());
		addItem(id, c).andExpect(status().isCreated());
		addItem(id, b)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("ALREADY_IN_COLLECTION"));

		mockMvc.perform(delete("/api/collections/{id}/items/{appleId}", id, a)
				.header(HttpHeaders.AUTHORIZATION, owner.bearer()))
			.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/collections/{id}", id))
			.andExpect(jsonPath("$.data.itemCount").value(2))
			.andExpect(jsonPath("$.data.items[*].track.appleId").value(contains(b, c)))
			.andExpect(jsonPath("$.data.items[*].position").value(contains(1, 2)))
			.andExpect(jsonPath("$.data.isMine").value(false));
	}

	@Test
	void 곡이_200개면_400_COLLECTION_FULL() throws Exception {
		Long id = create(owner, "가득", null);
		jdbcTemplate.update("UPDATE collections SET item_count = 200 WHERE id = ?", id);

		addItem(id, a)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("COLLECTION_FULL"));
	}

	@Test
	void 순서는_현재_곡과_같은_목록이어야_바뀐다() throws Exception {
		Long id = create(owner, "순서", null);
		addItem(id, a);
		addItem(id, b);
		addItem(id, c);

		perform(put("/api/collections/{id}/items/order", id), owner, "{\"appleIds\":[\"%s\",\"%s\",\"%s\"]}".formatted(c, a, b))
			.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/collections/{id}", id))
			.andExpect(jsonPath("$.data.items[*].track.appleId").value(contains(c, a, b)));

		// 빠진 곡, 중복, 없는 곡
		for (String body : List.of("[\"%s\",\"%s\"]".formatted(a, b), "[\"%s\",\"%s\",\"%s\"]".formatted(a, a, b),
			"[\"%s\",\"%s\",\"x\"]".formatted(a, b))) {
			perform(put("/api/collections/{id}/items/order", id), owner, "{\"appleIds\":" + body + "}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.code").value("ORDER_MISMATCH"));
		}
	}

	/* ========================= 목록 ========================= */

	@Test
	void 내_컬렉션은_비공개도_포함하고_containsTrack을_표시한다() throws Exception {
		Long open = create(owner, "공개", null);
		Long secret = create(owner, "비공개", false);
		addItem(secret, a);

		mockMvc.perform(get("/api/me/collections").param("containsTrack", a)
				.header(HttpHeaders.AUTHORIZATION, owner.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].collectionId").value(contains(secret.intValue(), open.intValue())))
			.andExpect(jsonPath("$.data[0].containsTrack").value(true))
			.andExpect(jsonPath("$.data[1].containsTrack").value(false));
		mockMvc.perform(get("/api/me/collections").header(HttpHeaders.AUTHORIZATION, owner.bearer()))
			.andExpect(jsonPath("$.data[0].containsTrack").doesNotExist());
		mockMvc.perform(get("/api/me/collections")).andExpect(status().isUnauthorized());
	}

	@Test
	void 탐색은_공개_3곡_이상만_표지는_앞_4곡() throws Exception {
		Long big = create(owner, "큰 컬렉션", null);
		String d = saveTrack("CD" + key, "라");
		String e = saveTrack("CE" + key, "마");
		for (String t : List.of(a, b, c, d, e)) {
			addItem(big, t);
		}
		Long small = create(owner, "작은 컬렉션", null);
		addItem(small, a);
		jdbcTemplate.update("UPDATE collections SET like_count = 1000000000 WHERE id IN (?, ?)", big, small);

		String body = mockMvc.perform(get("/api/collections").param("size", "50"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[0].collectionId").value(big))   // 좋아요가 가장 많음
			.andExpect(jsonPath("$.data.content[0].coverArtworkUrls", hasSize(4)))
			.andExpect(jsonPath("$.data.content[0].user.userId").value(owner.id()))
			.andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContain("\"collectionId\":" + small + ",");

		TestUser blocked = newUser();
		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", owner.id(), blocked.id());
		String blockedView = mockMvc.perform(get("/api/collections").param("size", "50")
				.header(HttpHeaders.AUTHORIZATION, blocked.bearer()))
			.andReturn().getResponse().getContentAsString();
		assertThat(blockedView).doesNotContain("\"collectionId\":" + big + ",");
	}

	@Test
	void 사용자_컬렉션은_남에게_공개만_본인에게_전부() throws Exception {
		Long open = create(owner, "공개", null);
		create(owner, "비공개", false);

		mockMvc.perform(get("/api/users/{id}/collections", owner.id()))
			.andExpect(jsonPath("$.data.totalElements").value(1))
			.andExpect(jsonPath("$.data.content[0].collectionId").value(open));
		mockMvc.perform(get("/api/users/{id}/collections", owner.id()).header(HttpHeaders.AUTHORIZATION, owner.bearer()))
			.andExpect(jsonPath("$.data.totalElements").value(2));
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions perform(MockHttpServletRequestBuilder request, TestUser user, String json) throws Exception {
		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private Long create(TestUser user, String title, Boolean isPublic) throws Exception {
		String json = isPublic == null ? "{\"title\":\"%s\"}".formatted(title)
			: "{\"title\":\"%s\",\"isPublic\":%s}".formatted(title, isPublic);
		return data(perform(post("/api/collections"), user, json).andExpect(status().isCreated()))
			.path("collectionId").asLong();
	}

	private ResultActions addItem(Long id, String appleId) throws Exception {
		return perform(post("/api/collections/{id}/items", id), owner, "{\"appleId\":\"%s\"}".formatted(appleId));
	}

	private String saveTrack(String appleId, String title) {
		LocalDate date = LocalDate.of(2024, 1, 1);
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범 " + title, "가수", date, null, null, null,
			1, true, List.of(), null, "https://art/" + appleId, null);
		catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, title, "가수", "앨범 " + title, 180_000L,
			date, null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + key, "가수", null, null))));
		return appleId;
	}
}
