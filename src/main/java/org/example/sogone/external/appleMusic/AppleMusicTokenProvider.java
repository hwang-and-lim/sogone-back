package org.example.sogone.external.appleMusic;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import org.example.sogone.external.appleMusic.dto.CachedToken;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;

/**
 * Apple Music API를 호출할 토큰을 만듬
 * Base64 키를 PrivateKey로 변환 후 메모리에 캐시
 * 토큰 만료 시간이 1시간 전이면 재발급
 */
@Slf4j
@Component
public class AppleMusicTokenProvider {
	private static final Duration REFRESH_BEFORE = Duration.ofHours(1);
	private static final Duration CLOCK_SKEW = Duration.ofMinutes(1);
	private static final String PEM_BEGIN = "-----BEGIN PRIVATE KEY-----";
	private static final String PEM_END = "-----END PRIVATE KEY-----";

	private final String teamId;
	private final String keyId;
	private final Duration tokenTTL;
	private final PrivateKey privateKey;
	private final Clock clock;

	private volatile CachedToken cached;

	@Autowired
	public AppleMusicTokenProvider(AppleMusicProperties properties) {
		this(properties, Clock.systemUTC());
	}

	AppleMusicTokenProvider(AppleMusicProperties properties, Clock clock) {
		this.teamId = properties.teamId();
		this.keyId = properties.keyId();
		this.tokenTTL = properties.tokenTTL();
		this.clock = clock;
		this.privateKey = parsePrivateKey(properties.privateKey());
	}

	public String getToken() {
		CachedToken current = cached;

		if (needsRefresh(current)) {
			synchronized (this) {
				current = cached;
				if (needsRefresh(current)) {
					current = createToken();
					cached = current;
					log.info("{} : Apple Music 토큰 발급", current.expiresAt());
				}
			}
		}

		return current.token();
	}

	public void invalidate() {
		cached = null;
	}

	private boolean needsRefresh(CachedToken token) {
		if (token == null) {
			return true;
		}

		Instant refreshAt = token.expiresAt().minus(REFRESH_BEFORE);

		return !clock.instant().isBefore(refreshAt);
	}

	private CachedToken createToken() {
		Instant now = clock.instant();
		Instant expiresAt = now.plus(tokenTTL);

		String token = Jwts.builder()
			.header()
			.keyId(keyId)
			.and()
			.issuer(teamId)
			.issuedAt(Date.from(now.minus(CLOCK_SKEW)))
			.expiration(Date.from(expiresAt))
			.signWith(privateKey, Jwts.SIG.ES256)
			.compact();

		return new CachedToken(token, expiresAt);
	}

	private static PrivateKey parsePrivateKey(String base64EncodePem) {
		try {
			String pem = new String(Base64.getMimeDecoder().decode(base64EncodePem), StandardCharsets.UTF_8);

			String keyBody = pem
				.replace(PEM_BEGIN, "")
				.replace(PEM_END, "")
				.replaceAll("\\s", "");

			byte[] keyBytes = Base64.getDecoder().decode(keyBody);

			return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
		} catch (Exception e) {
			throw new IllegalStateException("Apple Music private key를 읽을 수 없습니다.");
		}
	}
}
