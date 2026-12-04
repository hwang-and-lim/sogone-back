package org.example.sogone.admin;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.JsonNode;

class AdminReportApiIntegrationTest extends IntegrationTestSupport {
	private TestUser admin;
	private TestUser author;

	@BeforeEach
	void setUp() throws Exception {
		admin = newAdmin();
		author = newUser();
	}

	/* ========================= 목록·상세 ========================= */

	@Test
	void 신고는_대상별로_묶여_사유별_개수와_함께_온다() throws Exception {
		Long postId = writePost(author, "비 오는 날 포크 3곡");
		List<TestUser> reporters = reportPost(postId, "PROMO", "PROMO", "SPAM");

		JsonNode group = findGroup("PENDING", "POST", postId);
		assertThat(group.path("targetPreview").asString()).startsWith("비 오는 날 포크 3곡");
		assertThat(group.path("author").path("userId").asLong()).isEqualTo(author.id());
		assertThat(group.path("author").path("sanctionCount").asInt()).isZero();
		assertThat(group.path("reportCount").asInt()).isEqualTo(3);
		assertThat(group.path("reasons").path("PROMO").asInt()).isEqualTo(2);
		assertThat(group.path("reasons").path("SPAM").asInt()).isEqualTo(1);
		assertThat(group.path("status").asString()).isEqualTo("BLINDED");   // 3건이라 자동 블라인드
		assertThat(group.path("firstReportedAt").isMissingNode()).isFalse();

		JsonNode detail = data(admin(get("/api/admin/reports/targets/POST/{id}", postId)).andExpect(status().isOk()));
		assertThat(detail.path("target").path("content").asString()).contains("본문");
		assertThat(detail.path("target").path("status").asString()).isEqualTo("BLINDED");
		assertThat(detail.path("reports").size()).isEqualTo(3);
		assertThat(detail.path("reports").get(0).path("reporter").path("userId").asLong())
			.isEqualTo(reporters.getFirst().id());
		assertThat(detail.path("sanctions").isArray()).isTrue();
	}

	@Test
	void 운영자가_아니면_403_신고가_없는_대상은_404() throws Exception {
		mockMvc.perform(get("/api/admin/reports").header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/audit-logs").header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isForbidden());
		admin(get("/api/admin/reports/targets/POST/{id}", Long.MAX_VALUE))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("REPORT_NOT_FOUND"));
		admin(get("/api/admin/reports").param("status", "WHATEVER")).andExpect(status().isBadRequest());
	}

	/* ========================= 처리 ========================= */

	@Test
	void 문제없음이면_블라인드가_풀리고_신고는_DISMISSED_신고자에게_알림_작업_기록() throws Exception {
		Long postId = writePost(author, "제목");
		List<TestUser> reporters = reportPost(postId, "SPAM", "SPAM", "SPAM");
		assertThat(postStatus(postId)).isEqualTo("BLINDED");

		JsonNode result = data(resolve("POST", postId, "{\"decision\":\"DISMISS\",\"memo\":\"문제 없음\"}")
			.andExpect(status().isOk()));

		assertThat(result.path("targetStatus").asString()).isEqualTo("NORMAL");
		assertThat(result.path("reportStatus").asString()).isEqualTo("DISMISSED");
		assertThat(result.path("handledReports").asInt()).isEqualTo(3);
		assertThat(postStatus(postId)).isEqualTo("NORMAL");
		assertThat(jdbcTemplate.queryForList("""
			SELECT DISTINCT status || ':' || (handled_by = ?) || ':' || (handled_at IS NOT NULL)
			FROM reports WHERE target_type = 'POST' AND target_id = ?""", String.class, admin.id(), postId))
			.containsExactly("DISMISSED:true:true");
		for (TestUser reporter : reporters) {
			assertThat(jdbcTemplate.queryForObject("""
				SELECT count(*) FROM notifications WHERE user_id = ? AND type = 'REPORT_RESULT' AND target_type = 'REPORT'""",
				Integer.class, reporter.id())).isEqualTo(1);
		}
		JsonNode log = auditLogs("POST", postId).get(0);
		assertThat(log.path("action").asString()).isEqualTo("REPORT_DISMISS");
		assertThat(log.path("admin").path("userId").asLong()).isEqualTo(admin.id());
		assertThat(log.path("beforeValue").path("status").asString()).isEqualTo("BLINDED");
		assertThat(log.path("afterValue").path("status").asString()).isEqualTo("NORMAL");
		assertThat(log.path("memo").asString()).isEqualTo("문제 없음");

		resolve("POST", postId, "{\"decision\":\"REMOVE\"}")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("ALREADY_HANDLED"));
	}

	@Test
	void 삭제면_대상_REMOVED_신고_ACTIONED_남에게도_작성자에게도_안_보인다() throws Exception {
		Long postId = writePost(author, "광고");
		reportPost(postId, "PROMO");

		resolve("POST", postId, "{\"decision\":\"REMOVE\"}").andExpect(status().isOk());

		assertThat(postStatus(postId)).isEqualTo("REMOVED");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM reports WHERE target_type = 'POST' AND target_id = ?",
			String.class, postId)).isEqualTo("ACTIONED");
		mockMvc.perform(get("/api/posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, author.bearer()))
			.andExpect(status().isNotFound());
		assertThat(findGroup("DONE", "POST", postId).path("status").asString()).isEqualTo("ACTIONED");
		assertThat(auditLogs("POST", postId).get(0).path("action").asString()).isEqualTo("REPORT_RESOLVE");
	}

	@Test
	void 삭제와_제재면_작성자가_제한되고_세션이_지워지고_제재_기록과_알림() throws Exception {
		Long commentId = jdbcTemplate.queryForObject("""
			INSERT INTO comments (post_id, user_id, body) VALUES (?, ?, '욕설') RETURNING id""", Long.class,
			writePost(newUser(), "글"), author.id());
		reportTarget(commentId, "COMMENT", "ABUSE");

		JsonNode result = data(resolve("COMMENT", commentId, """
			{"decision":"REMOVE_AND_SANCTION",
			 "sanction":{"action":"RESTRICTED","durationDays":7,"reason":"욕설 반복","internalMemo":"지난달에도 경고"}}""")
			.andExpect(status().isOk()));

		assertThat(result.path("sanction").path("status").asString()).isEqualTo("APPLIED");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM comments WHERE id = ?", String.class, commentId))
			.isEqualTo("REMOVED");
		assertThat(jdbcTemplate.queryForObject("""
			SELECT status || ':' || (restricted_until BETWEEN now() + INTERVAL '6 days 23 hours' AND now() + INTERVAL '7 days 1 hour')
			FROM users WHERE id = ?""", String.class, author.id())).isEqualTo("RESTRICTED:true");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM user_sessions WHERE user_id = ?", Integer.class,
			author.id())).isZero();
		assertThat(jdbcTemplate.queryForObject("""
			SELECT action || ':' || duration_days || ':' || (report_id IS NOT NULL) || ':' || created_by
			FROM user_sanctions WHERE user_id = ?""", String.class, author.id()))
			.isEqualTo("RESTRICTED:7:true:" + admin.id());
		assertThat(jdbcTemplate.queryForObject("""
			SELECT message FROM notifications WHERE user_id = ? AND type = 'SANCTION'""", String.class, author.id()))
			.contains("7일").contains("욕설 반복");
		JsonNode sanctionLog = auditLogs("USER", author.id()).get(0);
		assertThat(sanctionLog.path("action").asString()).isEqualTo("SANCTION_APPLY");
		assertThat(sanctionLog.path("beforeValue").path("status").asString()).isEqualTo("ACTIVE");
		assertThat(sanctionLog.path("afterValue").path("status").asString()).isEqualTo("RESTRICTED");
		assertThat(sanctionLog.path("memo").asString()).isEqualTo("지난달에도 경고");

		JsonNode detail = data(admin(get("/api/admin/reports/targets/COMMENT/{id}", commentId)));
		assertThat(detail.path("author").path("sanctionCount").asInt()).isEqualTo(1);
		assertThat(detail.path("sanctions").get(0).path("action").asString()).isEqualTo("RESTRICTED");
	}

	@Test
	void 제재_정보가_없거나_기간이_틀리면_400_처리되지_않는다() throws Exception {
		Long postId = writePost(author, "글");
		reportPost(postId, "SPAM");

		resolve("POST", postId, "{\"decision\":\"REMOVE_AND_SANCTION\"}").andExpect(status().isBadRequest());
		resolve("POST", postId, """
			{"decision":"REMOVE_AND_SANCTION","sanction":{"action":"RESTRICTED","durationDays":3,"reason":"광고"}}""")
			.andExpect(status().isBadRequest());
		resolve("POST", postId, """
			{"decision":"REMOVE_AND_SANCTION","sanction":{"action":"RESTRICTED","reason":"광고"}}""")
			.andExpect(status().isBadRequest());

		assertThat(postStatus(postId)).isEqualTo("NORMAL");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM reports WHERE target_type = 'POST' AND target_id = ?",
			String.class, postId)).isEqualTo("PENDING");
	}

	@Test
	void 영구_제한은_승인_대기로_남고_바로_적용되지_않는다() throws Exception {
		Long postId = writePost(author, "글");
		reportPost(postId, "HATE");

		JsonNode result = data(resolve("POST", postId, """
			{"decision":"REMOVE_AND_SANCTION","sanction":{"action":"PERMANENT","reason":"혐오 표현"}}""")
			.andExpect(status().isOk()));

		assertThat(result.path("sanction").path("status").asString()).isEqualTo("PENDING_APPROVAL");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, author.id()))
			.isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("""
			SELECT count(*) FROM notifications WHERE user_id = ? AND type = 'SANCTION'""", Integer.class, author.id()))
			.isZero();
	}

	@Test
	void 사용자_신고는_삭제할_수_없고_제재나_문제없음만() throws Exception {
		reportTarget(author.id(), "USER", "ABUSE");

		resolve("USER", author.id(), "{\"decision\":\"REMOVE\"}").andExpect(status().isBadRequest());
		JsonNode result = data(resolve("USER", author.id(), """
			{"decision":"REMOVE_AND_SANCTION","sanction":{"action":"WARNING","reason":"욕설"}}""")
			.andExpect(status().isOk()));
		assertThat(result.path("targetStatus").asString()).isEqualTo("ACTIVE");
		assertThat(result.path("reportStatus").asString()).isEqualTo("ACTIONED");
	}

	@Test
	void 작업_기록은_최신순이고_조건으로_거른다() throws Exception {
		Long first = writePost(author, "하나");
		Long second = writePost(author, "둘");
		reportPost(first, "SPAM");
		reportPost(second, "SPAM");
		resolve("POST", first, "{\"decision\":\"DISMISS\"}").andExpect(status().isOk());
		resolve("POST", second, "{\"decision\":\"REMOVE\"}").andExpect(status().isOk());

		JsonNode page = data(admin(get("/api/admin/audit-logs").param("adminId", admin.id().toString()))
			.andExpect(status().isOk()));
		assertThat(page.path("content").size()).isEqualTo(2);
		assertThat(page.path("content").get(0).path("targetId").asLong()).isEqualTo(second);
		assertThat(page.path("content").get(1).path("targetId").asLong()).isEqualTo(first);
		assertThat(auditLogs("POST", first).size()).isEqualTo(1);
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions admin(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
		throws Exception {
		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, admin.bearer()));
	}

	private ResultActions resolve(String type, Long id, String body) throws Exception {
		return admin(post("/api/admin/reports/targets/{type}/{id}/resolve", type, id)
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	/** 새 사용자들이 글을 사유별로 하나씩 신고 */
	private List<TestUser> reportPost(Long postId, String... reasons) throws Exception {
		return reportTarget(postId, "POST", reasons);
	}

	private List<TestUser> reportTarget(Long targetId, String type, String... reasons) throws Exception {
		List<TestUser> reporters = new ArrayList<>();
		for (String reason : reasons) {
			TestUser reporter = newUser();
			mockMvc.perform(post("/api/reports").header(HttpHeaders.AUTHORIZATION, reporter.bearer())
					.contentType(MediaType.APPLICATION_JSON)
					.content(objectMapper.writeValueAsString(Map.of("targetType", type, "targetId", targetId,
						"reason", reason))))
				.andExpect(status().isCreated());
			reporters.add(reporter);
		}
		return reporters;
	}

	private JsonNode findGroup(String status, String type, Long targetId) throws Exception {
		for (int page = 0; ; page++) {
			JsonNode data = data(admin(get("/api/admin/reports").param("status", status).param("targetType", type)
				.param("page", "" + page).param("size", "50")).andExpect(status().isOk()));
			for (JsonNode group : data.path("content")) {
				if (group.path("targetId").asLong() == targetId) {
					return group;
				}
			}
			if (data.path("content").size() < 50) {
				throw new AssertionError("신고 묶음 없음: " + type + " " + targetId);
			}
		}
	}

	private JsonNode auditLogs(String targetType, Long targetId) throws Exception {
		return data(admin(get("/api/admin/audit-logs").param("targetType", targetType)
			.param("targetId", targetId.toString())).andExpect(status().isOk())).path("content");
	}

	private Long writePost(TestUser who, String title) {
		Long genreId = jdbcTemplate.queryForObject("SELECT id FROM genres ORDER BY id LIMIT 1", Long.class);
		return jdbcTemplate.queryForObject("""
			INSERT INTO posts (user_id, type, genre_id, title, body) VALUES (?, 'TALK', ?, ?, '본문') RETURNING id""",
			Long.class, who.id(), genreId, title);
	}

	private String postStatus(Long postId) {
		return jdbcTemplate.queryForObject("SELECT status FROM posts WHERE id = ?", String.class, postId);
	}
}
