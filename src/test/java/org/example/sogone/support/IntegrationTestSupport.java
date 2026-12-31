package org.example.sogone.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 통합 테스트 공통 설정.
 * - DB / Redis: Testcontainers PostgreSQL, Redis (Docker 필요)
 * - 외부 값(.env)에 의존하지 않도록 JWT / OAuth / Mail 설정을 테스트용 값으로 고정
 */
@SpringBootTest(properties = {
	"jwt.secret-key=c29nb25lLXRlc3Qtb25seS1qd3Qtc2VjcmV0LWtleS0wMTIzNDU2Nzg5",
	"oauth.kakao.app-id=1",
	"oauth.kakao.rest-api-key=test",
	"oauth.kakao.client-secret=test",
	"oauth.kakao.redirect-uris=http://localhost:3000/callback",
	"oauth.google.client-ids=test-google-client",
	"oauth.apple.client-ids=test-apple-client",
	"springdoc.api-docs.enabled=true",
	"springdoc.swagger-ui.enabled=true",
	"spring.mail.username=test@sogone.com",
	"spring.mail.password=test",
	"spring.data.redis.port=6379",   // 실제 접속 정보는 Testcontainers가 넣는다. .env가 없는 CI에서 숫자 변환 오류를 막는 값
	"spring.data.redis.password=",
	// 로컬 .env에 실제 키가 있어도 테스트가 저장소를 부르지 않게 비운다
	"image-storage.endpoint=",
	"apple.music.team-id=TESTTEAM00",
	"apple.music.key-id=TESTKEY000",
	// 재시도 대기를 줄여 테스트 시간을 아끼고, 통계는 테스트가 직접 flush하도록 자동 반영 주기를 길게 둔다
	"apple.music.resilience.retry.initial-backoff=10ms",
	"apple.music.stats.flush-interval=PT1H",
	"community.hot-score.interval=PT1H",
	"outbox.poll-interval=PT1H",
	"admin.sanction-expiry-cron=-",
	// 테스트는 같은 사용자로 글·댓글을 여러 개 쓰므로 도배 방지 한도를 크게 둔다 (한도 동작은 카운터를 채워 확인)
	"community.rate-limit.post-max=1000",
	"community.rate-limit.comment-max=1000",
	// 모든 테스트가 같은 IP(127.0.0.1)로 요청하므로 IP당 한도도 크게 둔다
	"app.ip-rate-limit.login.max=100000",
	"app.ip-rate-limit.social.max=100000",
	"app.ip-rate-limit.send-code.max=100000",
	"app.ip-rate-limit.verify-code.max=100000",
	"app.ip-rate-limit.search.max=100000",
	// 테스트 전용으로 생성한 EC P-256 키 (Apple 키 아님). 실제 Apple 호출에는 쓸 수 없다
	"apple.music.private-key=LS0tLS1CRUdJTiBQUklWQVRFIEtFWS0tLS0tCk1JR0hBZ0VBTUJNR0J5cUdTTTQ5QWdFR0NDcUdTTTQ5QXdFSEJHMHdhd0lCQVFRZ1dlWGwvSXMybk9LUTA3N1QKUHVJTUEyaVkzcDcwL1BzV3AyQkRlcWpTYmtPaFJBTkNBQVROYlF5SHU2aHA2aGtBYU1aaVlrM3lqVzI5eVpyWQpTZzluNXlHS1l0MlBCVFBIUHk1QUYweHFTRHJ3L0pxamxEN2tnN3pFWTVONitaWkVHdGhFZXVMNgotLS0tLUVORCBQUklWQVRFIEtFWS0tLS0tCg=="
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTestSupport {

	protected static final String PASSWORD = "password123";

	@Autowired
	protected MockMvc mockMvc;

	@Autowired
	protected ObjectMapper objectMapper;

	@Autowired
	protected JdbcTemplate jdbcTemplate;

	@Autowired
	protected StringRedisTemplate redisTemplate;

	/** 처리하지 않은 인기곡 저장 요청을 지운다. 남아 있으면 Apple을 mock하지 않은 테스트가 실제로 호출한다 */
	@AfterEach
	void clearArtistTrackRequests() {
		jdbcTemplate.update("""
			DELETE FROM outbox_events WHERE event_type IN ('ArtistTracksRequested', 'CandidatesRequested') AND published_at IS NULL
			""");
	}

	/** 테스트끼리 데이터가 겹치지 않도록 고유한 이메일 생성 */
	protected String uniqueEmail() {
		return "user-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
	}

	/** 2~30자 닉네임 규칙에 맞는 고유 닉네임 생성 */
	protected String uniqueNickname() {
		return "nick-" + UUID.randomUUID().toString().substring(0, 8);
	}

	protected ResultActions postJson(String url, String body) throws Exception {
		return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	/** 이메일 인증을 마친 상태로 회원가입 */
	protected ResultActions signup(String email, String platform) throws Exception {
		markEmailVerified(email);
		return postJson("/api/auth/signup", """
			{"email":"%s","password":"%s","nickname":"%s","platform":"%s"}
			""".formatted(email, PASSWORD, uniqueNickname(), platform));
	}

	/** 인증 코드 확인 단계를 건너뛰고 인증 완료 표시만 저장 */
	protected void markEmailVerified(String email) {
		redisTemplate.opsForValue().set("email-verify:verified:" + email, "1", Duration.ofMinutes(5));
	}

	protected ResultActions login(String email, String password, String platform) throws Exception {
		return postJson("/api/auth/login", """
			{"email":"%s","password":"%s","platform":"%s"}
			""".formatted(email, password, platform));
	}

	/** 테스트용 가입 사용자 (DB id + access token) */
	protected record TestUser(Long id, String token, String email) {
		/** Authorization 헤더 값 */
		public String bearer() {
			return "Bearer " + token;
		}
	}

	/** 이메일 가입 후 id·토큰을 돌려준다 */
	protected TestUser newUser() throws Exception {
		String email = uniqueEmail();
		String token = data(signup(email, "IOS")).path("accessToken").asString();
		Long id = jdbcTemplate.queryForObject(
			"SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, email);
		return new TestUser(id, token, email);
	}

	/** 관리자 권한 access token (DB 사용자 id와 함께) */
	protected TestUser newAdmin() throws Exception {
		TestUser user = newUser();
		jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", user.id());
		org.example.sogone.user.entity.User admin = org.example.sogone.user.entity.User.builder().nickname("admin").build();
		org.springframework.test.util.ReflectionTestUtils.setField(admin, "id", user.id());
		org.springframework.test.util.ReflectionTestUtils.setField(admin, "role",
			org.example.sogone.user.entity.type.Role.ADMIN);
		return new TestUser(user.id(), jwtTokenProviderForTests.generateAccessToken(admin), user.email());
	}

	@Autowired
	private org.example.sogone.security.jwt.JwtTokenProvider jwtTokenProviderForTests;

	/** 응답 body의 data 필드 */
	protected JsonNode data(ResultActions result) throws Exception {
		String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		return objectMapper.readTree(body).path("data");
	}
}
