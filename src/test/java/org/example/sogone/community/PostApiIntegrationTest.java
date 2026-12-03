package org.example.sogone.community;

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

/**
 * 커뮤니티 글쓰기·상세·수정·삭제 (POST/GET/PATCH/DELETE /api/posts), 사용자 글 목록 통합 테스트.
 * 첨부 곡은 테스트마다 새로 저장해(Apple 호출 없음) 다른 테스트와 섞이지 않게 한다
 */
class PostApiIntegrationTest extends IntegrationTestSupport {

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String key;
	private Long genreId;
	private Long otherGenreId;
	private String trackAppleId;
	private Long trackId;
	private String albumAppleId;
	private String track2AppleId;
	private TestUser author;

	@BeforeEach
	void setUp() throws Exception {
		key = UUID.randomUUID().toString().substring(0, 8);
		genreId = insertGenre("포크 " + key, "folk-" + key);
		otherGenreId = insertGenre("재즈 " + key, "jazz-" + key);
		trackAppleId = "T1" + key;
		trackId = saveTrack(trackAppleId, "비 오는 날");
		albumAppleId = "AL" + trackAppleId;
		track2AppleId = "T2" + key;
		Long track2Id = saveTrack(track2AppleId, "창가");
		setPrimaryGenre(trackId, genreId);
		setPrimaryGenre(track2Id, otherGenreId);
		author = newUser();
	}

	/* ========================= 글쓰기 ========================= */

	@Test
	void 추천_글을_쓰면_첨부_별점_복사_장르_자동_지정_태그가_저장된다() throws Exception {
		jdbcTemplate.update("INSERT INTO track_ratings (user_id, track_id, score) VALUES (?, ?, 9)", author.id(), trackId);

		create(author, """
			{"type":"RECOMMEND","title":" 비 오는 날 포크 ","body":"요즘 비가 자주 와서요",
			 "attachments":[{"trackAppleId":"%s"},{"albumAppleId":"%s"}],"tags":["#새벽감성%s","새벽감성%s"]}
			""".formatted(trackAppleId, albumAppleId, key, key))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.type").value("RECOMMEND"))
			.andExpect(jsonPath("$.data.title").value("비 오는 날 포크"))
			.andExpect(jsonPath("$.data.genre.id").value(genreId))
			.andExpect(jsonPath("$.data.genreAuto").value(true))
			.andExpect(jsonPath("$.data.isMine").value(true))
			.andExpect(jsonPath("$.data.status").value("NORMAL"))
			.andExpect(jsonPath("$.data.user.userId").value(author.id()))
			.andExpect(jsonPath("$.data.attachments", hasSize(2)))
			.andExpect(jsonPath("$.data.attachments[0].kind").value("TRACK"))
			.andExpect(jsonPath("$.data.attachments[0].track.appleId").value(trackAppleId))
			.andExpect(jsonPath("$.data.attachments[0].authorScore").value(9))
			.andExpect(jsonPath("$.data.attachments[0].myScore").value(9))
			.andExpect(jsonPath("$.data.attachments[0].inWishlist").value(false))
			.andExpect(jsonPath("$.data.attachments[1].kind").value("ALBUM"))
			.andExpect(jsonPath("$.data.attachments[1].position").value(2))
			.andExpect(jsonPath("$.data.attachments[1].album.appleId").value(albumAppleId))
			.andExpect(jsonPath("$.data.attachments[1].authorScore").value(nullValue()))
			.andExpect(jsonPath("$.data.tags", hasSize(1)))
			.andExpect(jsonPath("$.data.tags[0].name").value("새벽감성" + key));

		assertThat(recommendedTrackCount(author.id())).isEqualTo(1);
	}

	@Test
	void 장르를_고르면_자동_지정하지_않는다() throws Exception {
		create(author, """
			{"type":"TALK","title":"재즈 이야기","body":"본문","genreId":%d,"attachments":[{"trackAppleId":"%s"}]}
			""".formatted(otherGenreId, trackAppleId))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.genre.id").value(otherGenreId))
			.andExpect(jsonPath("$.data.genreAuto").value(false));

		assertThat(recommendedTrackCount(author.id())).isZero();   // RECOMMEND가 아니면 안 늘어남
	}

	@Test
	void 첨부도_장르도_없으면_400_GENRE_REQUIRED() throws Exception {
		create(author, """
			{"type":"TALK","title":"제목","body":"본문"}
			""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("GENRE_REQUIRED"));
	}

	@Test
	void 첨부_규칙과_태그_개수를_어기면_400() throws Exception {
		// 추천 글인데 첨부 없음
		create(author, """
			{"type":"RECOMMEND","title":"제목","body":"본문","genreId":%d}
			""".formatted(genreId)).andExpect(status().isBadRequest());
		// 한 항목에 곡·앨범 둘 다
		create(author, """
			{"type":"TALK","title":"제목","body":"본문","attachments":[{"trackAppleId":"%s","albumAppleId":"%s"}]}
			""".formatted(trackAppleId, albumAppleId)).andExpect(status().isBadRequest());
		// 태그 6개
		create(author, """
			{"type":"TALK","title":"제목","body":"본문","genreId":%d,"tags":["a1","a2","a3","a4","a5","a6"]}
			""".formatted(genreId)).andExpect(status().isBadRequest());
		// 제목 빈 값, 유형 없음
		create(author, """
			{"type":"TALK","title":" ","body":"본문","genreId":%d}
			""".formatted(genreId)).andExpect(status().isBadRequest());
		create(author, """
			{"title":"제목","body":"본문","genreId":%d}
			""".formatted(genreId)).andExpect(status().isBadRequest());
	}

	@Test
	void 로그인하지_않으면_401_이용_제한이면_403() throws Exception {
		mockMvc.perform(post("/api/posts").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());

		jdbcTemplate.update("UPDATE users SET status = 'RESTRICTED', restricted_until = now() + interval '1 day' WHERE id = ?",
			author.id());
		create(author, talk("제목"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.data.code").value("USER_RESTRICTED"));
	}

	/* ========================= 상세 ========================= */

	@Test
	void 상세는_공개이고_보는_사람의_별점과_담기_여부를_보여_준다() throws Exception {
		jdbcTemplate.update("INSERT INTO track_ratings (user_id, track_id, score) VALUES (?, ?, 8)", author.id(), trackId);
		Long postId = createId(author, """
			{"type":"RECOMMEND","title":"제목","body":"본문","attachments":[{"trackAppleId":"%s"}]}
			""".formatted(trackAppleId));

		mockMvc.perform(get("/api/posts/{id}", postId))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.body").value("본문"))
			.andExpect(jsonPath("$.data.isMine").value(false))
			.andExpect(jsonPath("$.data.likedByMe").value(false))
			.andExpect(jsonPath("$.data.attachments[0].authorScore").value(8))
			.andExpect(jsonPath("$.data.attachments[0].myScore").value(nullValue()));

		TestUser viewer = newUser();
		jdbcTemplate.update("INSERT INTO track_ratings (user_id, track_id, score) VALUES (?, ?, 4)", viewer.id(), trackId);
		jdbcTemplate.update("INSERT INTO wishlist_items (user_id, track_id) VALUES (?, ?)", viewer.id(), trackId);
		mockMvc.perform(get("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, viewer.bearer()))
			.andExpect(jsonPath("$.data.attachments[0].authorScore").value(8))
			.andExpect(jsonPath("$.data.attachments[0].myScore").value(4))
			.andExpect(jsonPath("$.data.attachments[0].inWishlist").value(true));
	}

	@Test
	void 블라인드_글은_남에게_404_작성자에게는_BLINDED로_보인다() throws Exception {
		Long postId = createId(author, talk("가려질 글"));
		jdbcTemplate.update("UPDATE posts SET status = 'BLINDED' WHERE id = ?", postId);

		mockMvc.perform(get("/api/posts/{id}", postId))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("POST_NOT_FOUND"));
		mockMvc.perform(get("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("BLINDED"));

		jdbcTemplate.update("UPDATE posts SET status = 'REMOVED' WHERE id = ?", postId);
		mockMvc.perform(get("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isNotFound());
	}

	/* ========================= 수정·삭제 ========================= */

	@Test
	void 수정은_보낸_필드만_바꾸고_첨부_태그는_통째로_바꾼다() throws Exception {
		Long postId = createId(author, """
			{"type":"RECOMMEND","title":"처음 제목","body":"처음 본문","tags":["처음%s"],
			 "attachments":[{"trackAppleId":"%s"}]}
			""".formatted(key, trackAppleId));

		patch(author, postId, """
			{"title":"바뀐 제목","attachments":[{"trackAppleId":"%s"},{"trackAppleId":"%s"}],"tags":["바뀜%s"]}
			""".formatted(track2AppleId, trackAppleId, key))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.title").value("바뀐 제목"))
			.andExpect(jsonPath("$.data.body").value("처음 본문"))
			.andExpect(jsonPath("$.data.attachments[*].track.appleId").value(contains(track2AppleId, trackAppleId)))
			.andExpect(jsonPath("$.data.genre.id").value(otherGenreId))   // 자동 지정 글이라 첫 곡 장르로 다시 고름
			.andExpect(jsonPath("$.data.tags", hasSize(1)))
			.andExpect(jsonPath("$.data.tags[0].name").value("바뀜" + key));
		assertThat(recommendedTrackCount(author.id())).isEqualTo(2);

		patch(author, postId, """
			{"genreId":%d}
			""".formatted(genreId))
			.andExpect(jsonPath("$.data.genre.id").value(genreId))
			.andExpect(jsonPath("$.data.genreAuto").value(false))
			.andExpect(jsonPath("$.data.attachments", hasSize(2)));

		// 추천 글의 첨부를 모두 빼면 400
		patch(author, postId, """
			{"attachments":[]}
			""").andExpect(status().isBadRequest());
	}

	@Test
	void 남의_글은_수정_삭제할_수_없다() throws Exception {
		Long postId = createId(author, talk("내 글"));
		TestUser other = newUser();

		patch(other, postId, """
			{"title":"남이 고침"}
			""")
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.data.code").value("FORBIDDEN"));
		mockMvc.perform(delete("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, other.bearer()))
			.andExpect(status().isForbidden());
	}

	@Test
	void 삭제하면_204이고_이후_상세_수정은_404() throws Exception {
		Long postId = createId(author, talk("지울 글"));

		mockMvc.perform(delete("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isNoContent());

		assertThat(jdbcTemplate.queryForObject("SELECT deleted_at IS NOT NULL FROM posts WHERE id = ?", Boolean.class, postId))
			.isTrue();
		mockMvc.perform(get("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isNotFound());
		patch(author, postId, """
			{"title":"되살리기"}
			""").andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isNotFound());
	}

	/* ========================= 사용자 글 목록 ========================= */

	@Test
	void 사용자_글_목록은_최신순_정상_글만_본문은_120자_미리보기() throws Exception {
		String longBody = "가".repeat(130);
		Long first = createId(author, """
			{"type":"TALK","title":"첫 글","body":"%s","genreId":%d}
			""".formatted(longBody, genreId));
		Long second = createId(author, talk("둘째 글"));
		Long removed = createId(author, talk("지운 글"));
		mockMvc.perform(delete("/api/posts/{id}", removed).header(HttpHeaders.AUTHORIZATION, author.bearer()));

		mockMvc.perform(get("/api/users/{id}/posts", author.id()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.totalElements").value(2))
			.andExpect(jsonPath("$.data.content[*].postId").value(contains(second.intValue(), first.intValue())))
			.andExpect(jsonPath("$.data.content[1].bodyPreview").value("가".repeat(120)))
			.andExpect(jsonPath("$.data.content[0].body").doesNotExist());

		mockMvc.perform(get("/api/users/{id}/posts", -1L)).andExpect(status().isNotFound());
	}

	@Test
	void 차단_관계면_사용자_글_목록이_비어_있다() throws Exception {
		createId(author, talk("글"));
		TestUser viewer = newUser();
		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", author.id(), viewer.id());

		mockMvc.perform(get("/api/users/{id}/posts", author.id()).header(HttpHeaders.AUTHORIZATION, viewer.bearer()))
			.andExpect(jsonPath("$.data.totalElements").value(0));
	}

	/* ========================= 헬퍼 ========================= */

	private String talk(String title) {
		return """
			{"type":"TALK","title":"%s","body":"본문","genreId":%d}
			""".formatted(title, genreId);
	}

	private ResultActions create(TestUser user, String json) throws Exception {
		return mockMvc.perform(post("/api/posts").header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private Long createId(TestUser user, String json) throws Exception {
		return data(create(user, json).andExpect(status().isCreated())).path("postId").asLong();
	}

	private ResultActions patch(TestUser user, Long postId, String json) throws Exception {
		return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/posts/{id}", postId)
			.header(HttpHeaders.AUTHORIZATION, user.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	/** 저장할 때 붙은 기본 장르 대신 이 장르를 대표 장르로 */
	private void setPrimaryGenre(Long trackId, Long genreId) {
		jdbcTemplate.update("UPDATE track_genres SET is_primary = false WHERE track_id = ?", trackId);
		jdbcTemplate.update("INSERT INTO track_genres (track_id, genre_id, is_primary) VALUES (?, ?, true)", trackId, genreId);
	}

	private int recommendedTrackCount(Long userId) {
		return jdbcTemplate.queryForList("SELECT recommended_track_count FROM user_stats WHERE user_id = ?",
			Integer.class, userId).stream().findFirst().orElse(0);
	}

	private Long insertGenre(String name, String slug) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO genres (name, slug, sort_order, is_active) VALUES (?, ?, 0, true) RETURNING id
			""", Long.class, name, slug);
	}

	private Long saveTrack(String appleId, String title) {
		LocalDate date = LocalDate.of(2024, 1, 1);
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범 " + title, "가수", date, null, null, null, 1, true,
			List.of(), null, null, null);
		return catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, title, "가수", "앨범 " + title, 180_000L,
			date, null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + key, "가수", null, null))));
	}
}
