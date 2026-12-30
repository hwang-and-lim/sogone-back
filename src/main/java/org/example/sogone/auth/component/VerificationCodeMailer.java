package org.example.sogone.auth.component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;

/** 6자리 코드 만들기와 코드 메일 보내기 (가입 인증·비밀번호 재설정이 함께 쓴다) */
@Component
@RequiredArgsConstructor
public class VerificationCodeMailer {
	private static final String TEMPLATE = "templates/mail/verification-code.html";

	private final JavaMailSender javaMailSender;
	private final SecureRandom random = new SecureRandom();

	@Value("${spring.mail.username}")
	private String from;

	public String newCode() {
		return "%06d".formatted(random.nextInt(1_000_000));
	}

	/** @param title 메일 제목과 본문 제목 (예: "이메일 인증 코드") */
	public void send(String to, String title, String code, Duration ttl) {
		MimeMessage message = javaMailSender.createMimeMessage();
		try {
			MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
			helper.setFrom(from);
			helper.setTo(to);
			helper.setSubject("[소곤] " + title);
			helper.setText(content(title, code, ttl), true);
			javaMailSender.send(message);
		} catch (MessagingException e) {
			throw new IllegalStateException("메일 전송에 실패했습니다.", e);
		}
	}

	private String content(String title, String code, Duration ttl) {
		try {
			return new ClassPathResource(TEMPLATE).getContentAsString(StandardCharsets.UTF_8)
				.replace("{{title}}", title)
				.replace("{{code}}", code)
				.replace("{{ttl}}", String.valueOf(ttl.toMinutes()));
		} catch (IOException e) {
			throw new IllegalStateException("메일 템플릿을 읽을 수 없습니다.", e);
		}
	}
}
