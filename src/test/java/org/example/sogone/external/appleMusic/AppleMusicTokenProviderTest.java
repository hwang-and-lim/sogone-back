package org.example.sogone.external.appleMusic;

import static org.assertj.core.api.Assertions.*;
import static org.example.sogone.external.appleMusic.AppleMusicTestFixtures.*;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;

class AppleMusicTokenProviderTest {

	private static final Instant NOW = Instant.parse("2026-11-30T00:00:00Z");

	private KeyPair keyPair;
	private MutableClock clock;
	private AppleMusicTokenProvider provider;

	@BeforeEach
	void setUp() {
		keyPair = generateKeyPair();
		clock = new MutableClock(NOW);
		provider = new AppleMusicTokenProvider(properties(toEnvValue(keyPair)), clock);
	}

	@Test
	void 토큰에_kid_iss_exp가_들어가고_ES256으로_서명된다() {
		Jws<Claims> jws = parse(provider.getToken());

		assertThat(jws.getHeader().getKeyId()).isEqualTo(KEY_ID);
		assertThat(jws.getHeader().getAlgorithm()).isEqualTo("ES256");
		assertThat(jws.getPayload().getIssuer()).isEqualTo(TEAM_ID);
		assertThat(jws.getPayload().getExpiration()).isEqualTo(Date.from(NOW.plus(Duration.ofHours(12))));
		assertThat(jws.getPayload().getIssuedAt()).isBefore(Date.from(NOW)); // 시계 오차만큼 앞당겨짐
	}

	@Test
	void 만료_1시간_전까지는_캐시된_토큰을_재사용한다() {
		String first = provider.getToken();

		clock.advance(Duration.ofHours(10).plusMinutes(59));

		assertThat(provider.getToken()).isEqualTo(first);
	}

	@Test
	void 만료_1시간_전부터는_새_토큰을_만든다() {
		String first = provider.getToken();

		clock.advance(Duration.ofHours(11));
		String second = provider.getToken();

		assertThat(second).isNotEqualTo(first);
		assertThat(parse(second).getPayload().getExpiration())
			.isEqualTo(Date.from(NOW.plus(Duration.ofHours(23))));
	}

	@Test
	void invalidate하면_다음_요청에서_새_토큰을_만든다() {
		String first = provider.getToken();

		provider.invalidate();
		clock.advance(Duration.ofMinutes(1));

		assertThat(provider.getToken()).isNotEqualTo(first);
	}

	@Test
	void 줄바꿈이_섞인_Base64_키도_읽는다() {
		String wrapped = Base64.getMimeEncoder()
			.encodeToString(toPem(keyPair).getBytes(StandardCharsets.UTF_8));

		AppleMusicTokenProvider wrappedProvider = new AppleMusicTokenProvider(properties(wrapped), clock);

		assertThat(parse(wrappedProvider.getToken()).getPayload().getIssuer()).isEqualTo(TEAM_ID);
	}

	@Test
	void 잘못된_키면_생성할_때_실패한다() {
		assertThatThrownBy(() -> new AppleMusicTokenProvider(properties("not-a-key"), clock))
			.isInstanceOf(IllegalStateException.class);
	}

	private Jws<Claims> parse(String token) {
		// 서명 검증 + exp 검사 기준 시각을 테스트 시계에 맞춘다
		return Jwts.parser()
			.verifyWith(keyPair.getPublic())
			.clock(() -> Date.from(clock.instant()))
			.build()
			.parseSignedClaims(token);
	}

	/** 테스트에서 시간을 앞으로 돌릴 수 있는 Clock */
	private static final class MutableClock extends Clock {
		private Instant now;

		MutableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}
}
