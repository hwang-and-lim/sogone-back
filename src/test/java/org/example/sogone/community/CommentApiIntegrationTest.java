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
 * 댓글 쓰기·목록·삭제·좋아요 (/api/posts/{id}/comments, /api/comments/{id}) 와 글 카드의 bestComment 통합 테스트
 */
class CommentApiIntegrationTest extends IntegrationTestSupport {

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String key;
	private Long genreId;
	private TestUser author;
	private TestUser commenter;
	private Long postId;

	@BeforeEach
	void setUp() throws Exception {
		key = UUID.randomUUID().toString().substring(0, 8);
		genreId = jdbcTemplate.queryForObject(
			"INSERT INTO genres (name, slug, sort_order, is_active) VALUES (?, ?, 0, true) RETURNING id",
			Long.class, "장르 " + key, "cg-" + key);
		author = newUser();
		commenter = newUser();
		postId = writePost("REQUEST");
	}

	/* ========================= 쓰기 ========================= */

	@Test
	void 댓글을_쓰면_201_곡이_붙고_댓글_수가_늘어난다() throws Exception {
		String track = saveTrack("CT" + key);

		comment(commenter, postId, """
			{"body":" 이 곡도 좋아요 ","trackAppleIds":["%s"]}
			""".formatted(track))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.body").value("이 곡도 좋아요"))
			.andExpect(jsonPath("$.data.user.userId").value(commenter.id()))
			.andExpect(jsonPath("$.data.tracks[0].appleId").value(track))
			.andExpect(jsonPath("$.data.isMine").value(true))
			.andExpect(jsonPath("$.data.deleted").value(false))
			.andExpect(jsonPath("$.data.replies").isEmpty());

		assertThat(commentCount()).isEqualTo(1);
	}

	@Test
	void 대댓글은_1단계만_달_수_있다() throws Exception {
		Long parent = commentId(commenter, "부모");
		mockMvc.perform(post("/api/posts/{id}/comments", postId).header(HttpHeaders.AUTHORIZATION, author.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"답글\",\"parentId\":" + parent + "}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.replies").doesNotExist());
		Long reply = jdbcTemplate.queryForObject("SELECT id FROM comments WHERE parent_id = ?", Long.class, parent);

		comment(author, postId, "{\"body\":\"답글의 답글\",\"parentId\":" + reply + "}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("INVALID_PARENT"));
		// 다른 글의 댓글을 부모로 쓰면 404
		Long otherPost = writePost("TALK");
		comment(author, otherPost, "{\"body\":\"엉뚱한 부모\",\"parentId\":" + parent + "}")
			.andExpect(status().isNotFound());
	}

	@Test
	void 입력_규칙과_글_상태를_확인한다() throws Exception {
		comment(commenter, postId, "{\"body\":\" \"}").andExpect(status().isBadRequest());
		comment(commenter, postId, "{\"body\":\"" + "가".repeat(1001) + "\"}").andExpect(status().isBadRequest());
		comment(commenter, postId, "{\"body\":\"곡 4개\",\"trackAppleIds\":[\"a\",\"b\",\"c\",\"d\"]}")
			.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/posts/{id}/comments", postId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"body\":\"비로그인\"}")).andExpect(status().isUnauthorized());

		jdbcTemplate.update("UPDATE posts SET status = 'BLINDED' WHERE id = ?", postId);
		comment(commenter, postId, "{\"body\":\"블라인드 글\"}")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("POST_NOT_FOUND"));
	}

	/* ========================= 목록 ========================= */

	@Test
	void 목록은_최상위_댓글로_페이지를_나누고_대댓글을_replies에_담는다() throws Exception {
		Long first = commentId(commenter, "첫째");
		Long second = commentId(author, "둘째");
		Long third = commentId(commenter, "셋째");
		reply(author, first, "첫째의 답글 1");
		reply(commenter, first, "첫째의 답글 2");

		list(postId, "OLDEST", 0, 2, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.totalElements").value(3))
			.andExpect(jsonPath("$.data.hasNext").value(true))
			.andExpect(jsonPath("$.data.content[*].commentId").value(contains(first.intValue(), second.intValue())))
			.andExpect(jsonPath("$.data.content[0].replies[*].body").value(contains("첫째의 답글 1", "첫째의 답글 2")))
			.andExpect(jsonPath("$.data.content[0].replies[0].replies").doesNotExist())
			.andExpect(jsonPath("$.data.content[1].replies").isEmpty());
		list(postId, "OLDEST", 1, 2, null)
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].commentId").value(third));
	}

	@Test
	void 삭제된_댓글은_대댓글이_있을_때만_자리를_남기고_블라인드는_가린다() throws Exception {
		Long withReply = commentId(commenter, "답글 있는 댓글");
		reply(author, withReply, "답글");
		Long alone = commentId(commenter, "혼자인 댓글");
		Long blinded = commentId(commenter, "가려질 댓글");
		jdbcTemplate.update("UPDATE comments SET status = 'BLINDED' WHERE id = ?", blinded);

		deleteComment(commenter, withReply).andExpect(status().isNoContent());
		deleteComment(commenter, alone).andExpect(status().isNoContent());

		list(postId, "OLDEST", 0, 20, null)
			.andExpect(jsonPath("$.data.totalElements").value(2))
			.andExpect(jsonPath("$.data.content[0].commentId").value(withReply))
			.andExpect(jsonPath("$.data.content[0].deleted").value(true))
			.andExpect(jsonPath("$.data.content[0].body").value("삭제된 댓글이에요"))
			.andExpect(jsonPath("$.data.content[0].user").value(nullValue()))
			.andExpect(jsonPath("$.data.content[0].replies", hasSize(1)))
			.andExpect(jsonPath("$.data.content[1].commentId").value(blinded))
			.andExpect(jsonPath("$.data.content[1].body").value("신고가 접수되어 가려진 댓글이에요"));
		assertThat(commentCount()).isEqualTo(2);   // 4개 중 2개 삭제
	}

	@Test
	void 차단_관계_사용자의_댓글은_빠지고_POPULAR는_좋아요순() throws Exception {
		Long plain = commentId(author, "보통");
		Long popular = commentId(commenter, "인기");
		TestUser fan = newUser();
		like(fan, popular).andExpect(status().isOk());

		list(postId, "POPULAR", 0, 20, null)
			.andExpect(jsonPath("$.data.content[*].commentId").value(contains(popular.intValue(), plain.intValue())));

		jdbcTemplate.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", fan.id(), commenter.id());
		list(postId, "OLDEST", 0, 20, fan)
			.andExpect(jsonPath("$.data.content", hasSize(1)))
			.andExpect(jsonPath("$.data.content[0].commentId").value(plain));
	}

	/* ========================= 삭제·좋아요 ========================= */

	@Test
	void 남의_댓글은_지울_수_없고_두_번_지우면_404() throws Exception {
		Long id = commentId(commenter, "내 댓글");

		deleteComment(author, id)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.data.code").value("FORBIDDEN"));
		deleteComment(commenter, id).andExpect(status().isNoContent());
		deleteComment(commenter, id).andExpect(status().isNotFound());
		assertThat(commentCount()).isZero();
	}

	@Test
	void 댓글_좋아요는_중복_호출해도_한_번만_세고_likedByMe에_반영된다() throws Exception {
		Long id = commentId(commenter, "좋은 댓글");

		like(author, id).andExpect(jsonPath("$.data.likeCount").value(1)).andExpect(jsonPath("$.data.liked").value(true));
		like(author, id).andExpect(jsonPath("$.data.likeCount").value(1));
		list(postId, "OLDEST", 0, 20, author).andExpect(jsonPath("$.data.content[0].likedByMe").value(true));

		mockMvc.perform(delete("/api/comments/{id}/like", id).header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(jsonPath("$.data.likeCount").value(0))
			.andExpect(jsonPath("$.data.liked").value(false));

		deleteComment(commenter, id);
		like(author, id).andExpect(status().isNotFound()).andExpect(jsonPath("$.data.code").value("COMMENT_NOT_FOUND"));
	}

	/* ========================= 베스트 답변 ========================= */

	@Test
	void 찾아요_글에는_좋아요가_가장_많은_댓글이_bestComment로_붙는다() throws Exception {
		mockMvc.perform(get("/api/posts/{id}", postId)).andExpect(jsonPath("$.data.bestComment").value(nullValue()));

		Long less = commentId(commenter, "덜 좋은 답");
		Long best = commentId(author, "베스트 답");
		like(commenter, best);
		like(newUser(), best);
		like(author, less);

		mockMvc.perform(get("/api/posts/{id}", postId))
			.andExpect(jsonPath("$.data.bestComment.commentId").value(best))
			.andExpect(jsonPath("$.data.bestComment.likeCount").value(2));
		mockMvc.perform(get("/api/posts").param("genre", "cg-" + key).param("sort", "LATEST"))
			.andExpect(jsonPath("$.data.content[0].bestComment.commentId").value(best));

		// 이야기(TALK) 글에는 붙지 않는다
		Long talk = writePost("TALK");
		Long talkComment = commentId(commenter, talk, "이야기 댓글");
		like(author, talkComment);
		mockMvc.perform(get("/api/posts/{id}", talk)).andExpect(jsonPath("$.data.bestComment").value(nullValue()));
	}

	/* ========================= 헬퍼 ========================= */

	private Long writePost(String type) throws Exception {
		return data(mockMvc.perform(post("/api/posts").header(HttpHeaders.AUTHORIZATION, author.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"type\":\"%s\",\"title\":\"제목\",\"body\":\"본문\",\"genreId\":%d}".formatted(type, genreId)))
			.andExpect(status().isCreated())).path("postId").asLong();
	}

	private ResultActions comment(TestUser user, Long post, String json) throws Exception {
		return mockMvc.perform(post("/api/posts/{id}/comments", post).header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private Long commentId(TestUser user, String body) throws Exception {
		return commentId(user, postId, body);
	}

	private Long commentId(TestUser user, Long post, String body) throws Exception {
		return data(comment(user, post, "{\"body\":\"" + body + "\"}").andExpect(status().isCreated()))
			.path("commentId").asLong();
	}

	private void reply(TestUser user, Long parentId, String body) throws Exception {
		comment(user, postId, "{\"body\":\"%s\",\"parentId\":%d}".formatted(body, parentId))
			.andExpect(status().isCreated());
	}

	private ResultActions list(Long post, String sort, int page, int size, TestUser viewer) throws Exception {
		var request = get("/api/posts/{id}/comments", post).param("sort", sort)
			.param("page", String.valueOf(page)).param("size", String.valueOf(size));
		if (viewer != null) {
			request.header(HttpHeaders.AUTHORIZATION, viewer.bearer());
		}
		return mockMvc.perform(request);
	}

	private ResultActions deleteComment(TestUser user, Long id) throws Exception {
		return mockMvc.perform(delete("/api/comments/{id}", id).header(HttpHeaders.AUTHORIZATION, user.bearer()));
	}

	private ResultActions like(TestUser user, Long id) throws Exception {
		return mockMvc.perform(put("/api/comments/{id}/like", id).header(HttpHeaders.AUTHORIZATION, user.bearer()));
	}

	private int commentCount() {
		return jdbcTemplate.queryForObject("SELECT comment_count FROM posts WHERE id = ?", Integer.class, postId);
	}

	private String saveTrack(String appleId) {
		LocalDate date = LocalDate.of(2024, 1, 1);
		CatalogAlbum album = new CatalogAlbum("AL" + appleId, "앨범", "가수", date, null, null, null, 1, true,
			List.of(), null, null, null);
		catalogUpsertService.trackUpsert(new CatalogTrack(appleId, null, "곡", "가수", "앨범", 180_000L,
			date, null, null, 1, 1, List.of(), null, null, null, null, true, album,
			List.of(new CatalogArtist("AR" + key, "가수", null, null))));
		return appleId;
	}
}
