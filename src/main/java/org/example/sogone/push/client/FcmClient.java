package org.example.sogone.push.client;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Android·웹 푸시 (FCM HTTP v1).
 * 서비스 계정 키로 만든 JWT(RS256)를 Google OAuth 토큰으로 바꿔 쓰고, 만료 5분 전까지 재사용한다.
 * 404·UNREGISTERED는 무효 토큰, 그 밖의 실패는 다시 시도
 */
@Slf4j
@Component
public class FcmClient {
	private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
	private static final Duration REFRESH_BEFORE = Duration.ofMinutes(5);

	private final PushProperties.Fcm properties;
	private final ObjectMapper objectMapper;
	private final HttpClient httpClient;
	private final Clock clock;
	private final String clientEmail;
	private final String tokenUri;
	private final PrivateKey privateKey;

	private volatile String accessToken;
	private volatile Instant accessTokenExpiresAt = Instant.EPOCH;

	@Autowired
	public FcmClient(PushProperties properties, ObjectMapper objectMapper) {
		this(properties, objectMapper, Clock.systemUTC());
	}

	FcmClient(PushProperties properties, ObjectMapper objectMapper, Clock clock) {
		this.properties = properties.fcm();
		this.objectMapper = objectMapper;
		this.clock = clock;
		this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
		if (this.properties.configured()) {
			JsonNode account = objectMapper.readTree(PrivateKeys.decodeBase64(this.properties.serviceAccount()));
			this.clientEmail = account.path("client_email").asString();
			this.tokenUri = account.path("token_uri").asString("https://oauth2.googleapis.com/token");
			this.privateKey = PrivateKeys.parsePem(account.path("private_key").asString(), "RSA");
		} else {
			this.clientEmail = null;
			this.tokenUri = null;
			this.privateKey = null;
		}
	}

	public boolean configured() {
		return privateKey != null;
	}

	public PushResult send(PushMessage message) {
		if (!configured()) {
			log.info("FCM 키가 없어 발송 생략: title={}", message.title());
			return PushResult.SKIPPED;
		}
		Map<String, Object> body = Map.of("message", Map.of(
			"token", message.token(),
			"notification", Map.of("title", message.title(), "body", message.body()),
			"data", message.data()));
		HttpRequest request = HttpRequest.newBuilder(URI.create(
				properties.baseUrlOrDefault() + "/v1/projects/" + properties.projectId() + "/messages:send"))
			.timeout(Duration.ofSeconds(10))
			.header("Authorization", "Bearer " + accessToken())
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
			.build();
		HttpResponse<String> response = call(request, "FCM");

		int status = response.statusCode();
		if (status == 200) {
			return PushResult.SENT;
		}
		if (status == 404 || response.body().contains("UNREGISTERED")) {
			return PushResult.INVALID_TOKEN;
		}
		if (status == 401) {
			accessToken = null;   // 다음 시도에 새 OAuth 토큰
		}
		throw new PushSendException("FCM 발송 실패: " + status);
	}

	private String accessToken() {
		if (accessToken != null && clock.instant().isBefore(accessTokenExpiresAt.minus(REFRESH_BEFORE))) {
			return accessToken;
		}
		synchronized (this) {
			Instant now = clock.instant();
			if (accessToken != null && now.isBefore(accessTokenExpiresAt.minus(REFRESH_BEFORE))) {
				return accessToken;
			}
			String assertion = Jwts.builder()
				.issuer(clientEmail)
				.audience().add(tokenUri).and()
				.claim("scope", SCOPE)
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofHours(1))))
				.signWith(privateKey, Jwts.SIG.RS256)
				.compact();
			String form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer",
				StandardCharsets.UTF_8) + "&assertion=" + assertion;
			HttpResponse<String> response = call(HttpRequest.newBuilder(URI.create(tokenUri))
				.timeout(Duration.ofSeconds(10))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(form)).build(), "Google OAuth");
			if (response.statusCode() != 200) {
				throw new PushSendException("FCM 인증 토큰 발급 실패: " + response.statusCode());
			}
			JsonNode json = objectMapper.readTree(response.body());
			accessToken = json.path("access_token").asString();
			accessTokenExpiresAt = now.plusSeconds(json.path("expires_in").asLong(3600));
			return accessToken;
		}
	}

	private HttpResponse<String> call(HttpRequest request, String name) {
		try {
			return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
		} catch (Exception e) {
			throw new PushSendException(name + " 연결 실패", e);
		}
	}
}
