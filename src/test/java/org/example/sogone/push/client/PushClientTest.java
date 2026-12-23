package org.example.sogone.push.client;

import static org.assertj.core.api.Assertions.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.ObjectMapper;

/**
 * FCM·APNs 발송 클라이언트 테스트. 로컬 HTTP 서버로 Google·Apple 응답을 흉내 낸다.
 * 키는 테스트마다 새로 만든다 (실제 키 아님)
 */
class PushClientTest {
	private final ObjectMapper objectMapper = new ObjectMapper();
	private final PushMessage message = new PushMessage("device-token", "소곤", "민지님이 회원님의 글을 좋아해요",
		Map.of("type", "POST_LIKE"));

	private HttpServer server;
	private String baseUrl;
	private final AtomicInteger status = new AtomicInteger(200);
	private final AtomicReference<String> responseBody = new AtomicReference<>("{}");
	private final List<Map<String, String>> requests = new CopyOnWriteArrayList<>();

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/token", exchange -> respond(exchange, 200,
			"{\"access_token\":\"google-access\",\"expires_in\":3600}"));
		server.createContext("/", exchange -> respond(exchange, status.get(), responseBody.get()));
		server.start();
		baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
	}

	@AfterEach
	void stopServer() {
		server.stop(0);
	}

	/* ========================= APNs ========================= */

	@Test
	void APNs_성공이면_SENT_인증_헤더와_토픽을_보낸다() throws Exception {
		ApnsClient client = apns();

		assertThat(client.send(message)).isEqualTo(PushResult.SENT);
		Map<String, String> request = requests.getLast();
		assertThat(request.get("path")).isEqualTo("/3/device/device-token");
		assertThat(request.get("authorization")).startsWith("bearer ey");
		assertThat(request.get("apns-topic")).isEqualTo("com.example.sogone");
		assertThat(request.get("body")).contains("\"alert\"").contains("POST_LIKE");
	}

	@Test
	void APNs_410이나_BadDeviceToken이면_무효_토큰() throws Exception {
		ApnsClient client = apns();
		status.set(410);
		responseBody.set("{\"reason\":\"Unregistered\"}");
		assertThat(client.send(message)).isEqualTo(PushResult.INVALID_TOKEN);

		status.set(400);
		responseBody.set("{\"reason\":\"BadDeviceToken\"}");
		assertThat(client.send(message)).isEqualTo(PushResult.INVALID_TOKEN);
	}

	@Test
	void APNs_서버_오류면_다시_시도할_예외() throws Exception {
		ApnsClient client = apns();
		status.set(503);
		responseBody.set("{\"reason\":\"ServiceUnavailable\"}");

		assertThatThrownBy(() -> client.send(message)).isInstanceOf(PushSendException.class);
	}

	/* ========================= FCM ========================= */

	@Test
	void FCM은_OAuth_토큰을_받아_v1_API로_보내고_토큰을_재사용한다() throws Exception {
		FcmClient client = fcm();

		assertThat(client.send(message)).isEqualTo(PushResult.SENT);
		assertThat(client.send(message)).isEqualTo(PushResult.SENT);

		assertThat(requests.stream().filter(r -> r.get("path").equals("/token")).count()).isEqualTo(1);
		Map<String, String> send = requests.getLast();
		assertThat(send.get("path")).isEqualTo("/v1/projects/sogone-test/messages:send");
		assertThat(send.get("authorization")).isEqualTo("Bearer google-access");
		assertThat(send.get("body")).contains("\"token\":\"device-token\"");
	}

	@Test
	void FCM_404나_UNREGISTERED면_무효_토큰_5xx면_예외() throws Exception {
		FcmClient client = fcm();
		status.set(404);
		responseBody.set("{\"error\":{\"status\":\"NOT_FOUND\"}}");
		assertThat(client.send(message)).isEqualTo(PushResult.INVALID_TOKEN);

		status.set(400);
		responseBody.set("{\"error\":{\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}");
		assertThat(client.send(message)).isEqualTo(PushResult.INVALID_TOKEN);

		status.set(503);
		responseBody.set("{\"error\":{\"status\":\"UNAVAILABLE\"}}");
		assertThatThrownBy(() -> client.send(message)).isInstanceOf(PushSendException.class);
	}

	@Test
	void 키가_없으면_보내지_않고_SKIPPED() {
		PushProperties empty = new PushProperties(null, null);
		assertThat(new ApnsClient(empty, objectMapper).send(message)).isEqualTo(PushResult.SKIPPED);
		assertThat(new FcmClient(empty, objectMapper).send(message)).isEqualTo(PushResult.SKIPPED);
		assertThat(requests).isEmpty();
	}

	/* ========================= 헬퍼 ========================= */

	private ApnsClient apns() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
		generator.initialize(new ECGenParameterSpec("secp256r1"));
		String pem = pem(generator.generateKeyPair().getPrivate().getEncoded());
		return new ApnsClient(new PushProperties(null, new PushProperties.Apns("TEAM123456", "KEY1234567",
			"com.example.sogone", base64(pem), true, baseUrl)), objectMapper);
	}

	private FcmClient fcm() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		String pem = pem(generator.generateKeyPair().getPrivate().getEncoded());
		String account = objectMapper.writeValueAsString(Map.of("client_email", "push@sogone-test.iam.gserviceaccount.com",
			"private_key", pem, "token_uri", baseUrl + "/token"));
		return new FcmClient(new PushProperties(new PushProperties.Fcm("sogone-test", base64(account), baseUrl), null),
			objectMapper);
	}

	private static String pem(byte[] pkcs8) {
		return "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(pkcs8)
			+ "\n-----END PRIVATE KEY-----\n";
	}

	private static String base64(String value) {
		return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
	}

	private void respond(HttpExchange exchange, int code, String body) throws IOException {
		requests.add(Map.of(
			"path", exchange.getRequestURI().getPath(),
			"authorization", String.valueOf(exchange.getRequestHeaders().getFirst("authorization")),
			"apns-topic", String.valueOf(exchange.getRequestHeaders().getFirst("apns-topic")),
			"body", new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(code, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}
}
