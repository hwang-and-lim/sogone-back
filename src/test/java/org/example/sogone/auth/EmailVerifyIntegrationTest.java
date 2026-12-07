package org.example.sogone.auth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;

import org.example.sogone.auth.entity.UserAuthProvider;
import org.example.sogone.auth.entity.type.Provider;
import org.example.sogone.auth.repository.UserAuthProviderRepository;
import org.example.sogone.support.IntegrationTestSupport;
import org.example.sogone.user.entity.User;
import org.example.sogone.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

/**
 * 메일은 실제로 보내지 않고(JavaMailSender mock), 발송된 코드는 Redis에서 꺼내 사용한다.
 */
class EmailVerifyIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	JavaMailSender mailSender;

	@Autowired
	UserService userService;

	@Autowired
	UserAuthProviderRepository authProviderRepository;

	@BeforeEach
	void setUp() {
		given(mailSender.createMimeMessage()).willReturn(new MimeMessage((Session)null));
	}

	@Test
	void 코드를_발송하면_메일을_보내고_Redis에_저장한다() throws Exception {
		String email = uniqueEmail();

		sendCode(email).andExpect(status().isOk());

		then(mailSender).should().send(any(MimeMessage.class));
		assertThat(codeOf(email)).hasSize(6);
	}

	@Test
	void 코드를_인증하면_회원가입할_수_있다() throws Exception {
		String email = uniqueEmail();
		sendCode(email);

		verifyCode(email, codeOf(email)).andExpect(status().isOk());

		signupWithoutVerify(email).andExpect(status().isCreated());
	}

	@Test
	void 인증하지_않은_이메일은_회원가입할_수_없다() throws Exception {
		signupWithoutVerify(uniqueEmail())
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("NOT_VERIFY_EMAIL"));
	}

	@Test
	void 인증은_한_번만_사용할_수_있다() throws Exception {
		String email = uniqueEmail();
		sendCode(email);
		verifyCode(email, codeOf(email));
		signupWithoutVerify(email).andExpect(status().isCreated());

		signupWithoutVerify(email)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("NOT_VERIFY_EMAIL"));
	}

	@Test
	void 코드가_틀리면_400() throws Exception {
		String email = uniqueEmail();
		sendCode(email);

		verifyCode(email, wrongCode(codeOf(email)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("NO_MATCH_CODE"));
	}

	@Test
	void 코드를_5회_틀리면_올바른_코드도_막힌다() throws Exception {
		String email = uniqueEmail();
		sendCode(email);
		String code = codeOf(email);
		for (int i = 0; i < 5; i++) {
			verifyCode(email, wrongCode(code));
		}

		verifyCode(email, code)
			.andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.data.code").value("TOO_MANY_ATTEMPTS"));
	}

	@Test
	void 발송은_1시간에_5회까지만_할_수_있다() throws Exception {
		String email = uniqueEmail();
		for (int i = 0; i < 5; i++) {
			sendCode(email).andExpect(status().isOk());
		}

		sendCode(email)
			.andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.data.code").value("TOO_MANY_ATTEMPTS"));
	}

	@Test
	void 같은_이메일의_인증된_소셜_회원이_있으면_그_사용자에_연결한다() throws Exception {
		String email = uniqueEmail();
		User socialUser = userService.save(uniqueNickname());
		authProviderRepository.save(
			UserAuthProvider.ofSocial(socialUser, Provider.KAKAO, "k-" + email, email, true, Instant.now()));

		signup(email, "IOS").andExpect(status().isCreated());

		Long localUserId = jdbcTemplate.queryForObject(
			"select user_id from user_auth_providers where provider = 'LOCAL' and provider_user_id = ?",
			Long.class, email);
		assertThat(localUserId).isEqualTo(socialUser.getId());
	}

	@Test
	void 이메일로_가입된_주소는_메일을_보내지_않고_409() throws Exception {
		String email = uniqueEmail();
		sendCode(email);
		verifyCode(email, codeOf(email));
		signupWithoutVerify(email).andExpect(status().isCreated());
		clearInvocations(mailSender);
		redisTemplate.delete("email-verify:code:" + email);

		sendCode(email)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.data.code").value("DUPLICATE_EMAIL"));

		then(mailSender).should(never()).send(any(MimeMessage.class));
		assertThat(codeOf(email)).isNull();
		assertThat(redisTemplate.opsForValue().get("email-verify:send-count:" + email)).isEqualTo("1");
	}

	@Test
	void 소셜_계정만_있는_이메일은_인증_메일을_보낸다() throws Exception {
		String email = uniqueEmail();
		User socialUser = userService.save(uniqueNickname());
		authProviderRepository.save(
			UserAuthProvider.ofSocial(socialUser, Provider.KAKAO, "k-" + email, email, true, Instant.now()));

		sendCode(email).andExpect(status().isOk());

		then(mailSender).should().send(any(MimeMessage.class));
	}

	private ResultActions sendCode(String email) throws Exception {
		return postJson("/api/auth/email/send-code", """
			{"email":"%s"}
			""".formatted(email));
	}

	private ResultActions verifyCode(String email, String code) throws Exception {
		return postJson("/api/auth/email/verify", """
			{"email":"%s","code":"%s"}
			""".formatted(email, code));
	}

	/** markEmailVerified를 거치지 않는 회원가입 요청 */
	private ResultActions signupWithoutVerify(String email) throws Exception {
		return postJson("/api/auth/signup", """
			{"email":"%s","password":"%s","nickname":"%s","platform":"IOS"}
			""".formatted(email, PASSWORD, uniqueNickname()));
	}

	private String codeOf(String email) {
		return redisTemplate.opsForValue().get("email-verify:code:" + email);
	}

	private String wrongCode(String code) {
		return code.equals("000000") ? "111111" : "000000";
	}
}
