package org.example.sogone.push.client;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/** PEM(PKCS#8) 개인 키 읽기. 키 내용은 로그에 남기지 않는다 */
final class PrivateKeys {
	private PrivateKeys() {
	}

	static PrivateKey parsePem(String pem, String algorithm) {
		try {
			String body = pem.replace("-----BEGIN PRIVATE KEY-----", "")
				.replace("-----END PRIVATE KEY-----", "")
				.replaceAll("\\s", "");
			return KeyFactory.getInstance(algorithm)
				.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)));
		} catch (Exception e) {
			throw new IllegalStateException("푸시 개인 키를 읽을 수 없습니다 (" + algorithm + ")");
		}
	}

	static String decodeBase64(String value) {
		return new String(Base64.getMimeDecoder().decode(value.trim()), StandardCharsets.UTF_8);
	}
}
