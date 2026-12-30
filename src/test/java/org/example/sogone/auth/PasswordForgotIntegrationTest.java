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
import org.example.sogone.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

/** 비밀번호 찾기 (POST /api/auth/password/forgot, /confirm). 메일은 mock, 코드는 Redis에서 꺼내 쓴다 */
class PasswordForgotIntegrationTest extends IntegrationTestSupport {
	private static final String NEW_PASSWORD = "new-password-1";

	@MockitoBean
	JavaMailSender mailSender;
	@Autowired
	UserService userService;
	@Autowired
	UserAuthProviderRepository authProviderRepository;

	private String email;

	@BeforeEach
	void setUp() {
		given(mailSender.createMimeMessage()).willAnswer(inv -> new MimeMessage((Session)null));
		email = uniqueEmail();
	}

	@Test
	void 코드로_비밀번호를_바꾸면_새_비밀번호로만_로그인되고_기존_세션은_끊긴다() throws Exception {
		String refreshToken = data(signup(email, "IOS")).path("refreshToken").asString();

		forgot(" " + email.toUpperCase()).andExpect(status().isOk());
		ArgumentCaptor<MimeMessage> mail = ArgumentCaptor.forClass(MimeMessage.class);
		then(mailSender).should().send(mail.capture());
		assertThat(mail.getValue().getSubject()).isEqualTo("[소곤] 비밀번호 재설정 코드");

		String code = codeOf(email);
		confirm(email, code, NEW_PASSWORD).andExpect(status().isOk());

		login(email, PASSWORD, "IOS").andExpect(status().isUnauthorized());
		login(email, NEW_PASSWORD, "IOS").andExpect(status().isOk());
		postJson("/api/auth/reissue", "{\"refreshToken\":\"%s\"}".formatted(refreshToken))
			.andExpect(status().isUnauthorized());
		// 코드는 한 번만
		confirm(email, code, "another-pass-1").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("NO_MATCH_CODE"));
	}

	@Test
	void 잠긴_계정도_비밀번호를_바꾸면_바로_로그인된다() throws Exception {
		signup(email, "IOS");
		for (int i = 0; i < 5; i++) {
			login(email, "wrong-password", "IOS");
		}
		login(email, PASSWORD, "IOS").andExpect(jsonPath("$.data.code").value("ACCOUNT_LOCKED"));

		forgot(email);
		confirm(email, codeOf(email), NEW_PASSWORD).andExpect(status().isOk());

		login(email, NEW_PASSWORD, "IOS").andExpect(status().isOk());
	}

	@Test
	void 계정이_없거나_소셜로만_가입했으면_메일_없이_같은_응답을_준다() throws Exception {
		String social = uniqueEmail();
		authProviderRepository.save(UserAuthProvider.ofSocial(userService.save(uniqueNickname()), Provider.KAKAO,
			"k-" + social, social, true, Instant.now()));

		forgot(email).andExpect(status().isOk());
		forgot(social).andExpect(status().isOk());

		then(mailSender).should(never()).send(any(MimeMessage.class));
		confirm(email, "123456", NEW_PASSWORD).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("NO_MATCH_CODE"));
	}

	@Test
	void 코드를_5번_틀리면_맞는_코드도_막히고_다시_받으면_풀린다() throws Exception {
		signup(email, "IOS");
		forgot(email);
		String code = codeOf(email);
		String wrong = code.equals("000000") ? "111111" : "000000";
		for (int i = 0; i < 5; i++) {
			confirm(email, wrong, NEW_PASSWORD).andExpect(status().isBadRequest());
		}
		confirm(email, code, NEW_PASSWORD).andExpect(status().isTooManyRequests())
			.andExpect(header().exists(HttpHeaders.RETRY_AFTER));

		forgot(email);
		confirm(email, codeOf(email), NEW_PASSWORD).andExpect(status().isOk());
	}

	@Test
	void 가입_여부와_관계없이_1시간에_5번까지만_보낼_수_있다() throws Exception {
		for (int i = 0; i < 5; i++) {
			forgot(email).andExpect(status().isOk());
		}
		forgot(email).andExpect(status().isTooManyRequests());
	}

	@Test
	void 가입_인증_코드나_짧은_비밀번호로는_바꿀_수_없다() throws Exception {
		signup(email, "IOS");
		redisTemplate.opsForValue().set("email-verify:code:" + email, "123456");
		confirm(email, "123456", NEW_PASSWORD).andExpect(status().isBadRequest());

		forgot(email);
		confirm(email, codeOf(email), "short").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("INVALID_INPUT"));
		forgot("not-an-email").andExpect(jsonPath("$.data.code").value("INVALID_EMAIL"));
		login(email, PASSWORD, "IOS").andExpect(status().isOk());
	}

	private ResultActions forgot(String email) throws Exception {
		return postJson("/api/auth/password/forgot", "{\"email\":\"%s\"}".formatted(email));
	}

	private ResultActions confirm(String email, String code, String newPassword) throws Exception {
		return postJson("/api/auth/password/forgot/confirm", """
			{"email":"%s","code":"%s","newPassword":"%s"}
			""".formatted(email, code, newPassword));
	}

	private String codeOf(String email) {
		return redisTemplate.opsForValue().get("password-forgot:code:" + email);
	}
}
