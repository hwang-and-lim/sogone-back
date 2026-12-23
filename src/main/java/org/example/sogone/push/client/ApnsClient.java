package org.example.sogone.push.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.PrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.ObjectMapper;

/**
 * iOS 푸시 (APNs HTTP/2, .p8 토큰 인증).
 * 인증 JWT(ES256)는 Apple 권장대로 1시간보다 짧게(50분) 재사용한다.
 * 410 Unregistered·400 BadDeviceToken은 무효 토큰, 그 밖의 실패는 다시 시도
 */
@Slf4j
@Component
public class ApnsClient {
	private static final Duration TOKEN_TTL = Duration.ofMinutes(50);

	private final PushProperties.Apns properties;
	private final PrivateKey privateKey;
	private final HttpClient httpClient;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	private volatile String authToken;
	private volatile Instant authTokenIssuedAt = Instant.EPOCH;

	@Autowired
	public ApnsClient(PushProperties properties, ObjectMapper objectMapper) {
		this(properties, objectMapper, Clock.systemUTC());
	}

	ApnsClient(PushProperties properties, ObjectMapper objectMapper, Clock clock) {
		this.properties = properties.apns();
		this.objectMapper = objectMapper;
		this.clock = clock;
		this.privateKey = this.properties.configured()
			? PrivateKeys.parsePem(PrivateKeys.decodeBase64(this.properties.privateKey()), "EC") : null;
		this.httpClient = HttpClient.newBuilder().version(HttpClient.Version.HTTP_2)
			.connectTimeout(Duration.ofSeconds(5)).build();
	}

	public boolean configured() {
		return privateKey != null;
	}

	public PushResult send(PushMessage message) {
		if (!configured()) {
			log.info("APNs 키가 없어 발송 생략: title={}", message.title());
			return PushResult.SKIPPED;
		}
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("aps", Map.of("alert", Map.of("title", message.title(), "body", message.body()), "sound", "default"));
		payload.putAll(message.data());

		HttpRequest request = HttpRequest.newBuilder(
				URI.create(properties.baseUrlOrDefault() + "/3/device/" + message.token()))
			.timeout(Duration.ofSeconds(10))
			.header("authorization", "bearer " + authToken())
			.header("apns-topic", properties.bundleId())
			.header("apns-push-type", "alert")
			.POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
			.build();
		HttpResponse<String> response;
		try {
			response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
		} catch (Exception e) {
			throw new PushSendException("APNs 연결 실패", e);
		}

		int status = response.statusCode();
		if (status == 200) {
			return PushResult.SENT;
		}
		String reason = reason(response.body());
		if (status == 410 || "BadDeviceToken".equals(reason) || "Unregistered".equals(reason)
			|| "DeviceTokenNotForTopic".equals(reason)) {
			return PushResult.INVALID_TOKEN;
		}
		if (status == 403 && "ExpiredProviderToken".equals(reason)) {
			authToken = null;   // 다음 시도에 새 인증 토큰
		}
		throw new PushSendException("APNs 발송 실패: " + status + " " + reason);
	}

	private String reason(String body) {
		try {
			return objectMapper.readTree(body).path("reason").asString();
		} catch (Exception e) {
			return "";
		}
	}

	private String authToken() {
		Instant now = clock.instant();
		String token = authToken;
		if (token == null || !now.isBefore(authTokenIssuedAt.plus(TOKEN_TTL))) {
			synchronized (this) {
				if (authToken == null || !now.isBefore(authTokenIssuedAt.plus(TOKEN_TTL))) {
					authToken = Jwts.builder()
						.header().keyId(properties.keyId()).and()
						.issuer(properties.teamId())
						.issuedAt(Date.from(now))
						.signWith(privateKey, Jwts.SIG.ES256)
						.compact();
					authTokenIssuedAt = now;
				}
				token = authToken;
			}
		}
		return token;
	}
}
