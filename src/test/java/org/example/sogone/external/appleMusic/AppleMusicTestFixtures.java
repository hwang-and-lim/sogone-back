package org.example.sogone.external.appleMusic;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.util.Base64;

import tools.jackson.databind.json.JsonMapper;

/**
 * Apple Music 테스트 공통 도구.
 * - Apple .p8과 같은 형식(PKCS#8 EC P-256)의 테스트 키를 만든다
 * - src/test/resources/applemusic/ 아래 JSON 응답 예시를 DTO로 읽는다
 */
final class AppleMusicTestFixtures {

	static final String TEAM_ID = "TEAM123456";
	static final String KEY_ID = "KEY1234567";

	// 실제 운영 매퍼처럼 모르는 필드가 섞인 응답을 읽을 수 있는지 확인하기 위해 기본 설정 매퍼를 쓴다
	static final JsonMapper MAPPER = JsonMapper.builder().build();

	private AppleMusicTestFixtures() {
	}

	/** Apple .p8과 같은 P-256 키 쌍 */
	static KeyPair generateKeyPair() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
			generator.initialize(new ECGenParameterSpec("secp256r1"));
			return generator.generateKeyPair();
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	/** 개인 키 → PEM 텍스트 → Base64 한 줄 (.env에 넣는 값과 같은 형태) */
	static String toEnvValue(KeyPair keyPair) {
		return Base64.getEncoder().encodeToString(toPem(keyPair).getBytes(StandardCharsets.UTF_8));
	}

	static String toPem(KeyPair keyPair) {
		String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8))
			.encodeToString(keyPair.getPrivate().getEncoded());
		return "-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----\n";
	}

	static AppleMusicProperties properties(String privateKey) {
		return new AppleMusicProperties(
			TEAM_ID,
			KEY_ID,
			privateKey,
			"https://api.music.apple.com",
			"kr",
			"ko-KR",
			Duration.ofHours(12),
			Duration.ofSeconds(3),
			Duration.ofSeconds(3)
		);
	}

	static <T> T readJson(String fileName, Class<T> type) {
		try (InputStream in = AppleMusicTestFixtures.class.getResourceAsStream("/applemusic/" + fileName)) {
			if (in == null) {
				throw new IllegalStateException("테스트 파일이 없습니다: " + fileName);
			}
			return MAPPER.readValue(in, type);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
