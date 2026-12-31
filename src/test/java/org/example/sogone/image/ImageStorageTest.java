package org.example.sogone.image;

import static org.assertj.core.api.Assertions.*;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;

/** R2에 보내는 요청 모양 확인 (R2 대신 로컬 HTTP 서버가 받는다) */
class ImageStorageTest {
	private record Received(String line, Headers headers, byte[] body) {
	}

	private final List<Received> received = new CopyOnWriteArrayList<>();
	private volatile int status = 200;
	private HttpServer server;
	private ImageStorage storage;

	@BeforeEach
	void setUp() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			received.add(new Received(exchange.getRequestMethod() + " " + exchange.getRequestURI(),
				exchange.getRequestHeaders(), exchange.getRequestBody().readAllBytes()));
			exchange.sendResponseHeaders(status, -1);
			exchange.close();
		});
		server.start();
		storage = new ImageStorage(new ImageStorageProperties("http://127.0.0.1:" + server.getAddress().getPort(), "images",
			"test-key", "test-secret", "https://img.test/"));
	}

	@AfterEach
	void tearDown() {
		storage.close();
		server.stop(0);
	}

	@Test
	void 버킷에_JPG로_올리고_공개_주소를_돌려준다() {
		String url = storage.putJpeg("profiles/1/a.jpg", new byte[] {1, 2, 3});

		assertThat(url).isEqualTo("https://img.test/profiles/1/a.jpg");
		assertThat(received).hasSize(1);
		Received request = received.getFirst();
		assertThat(request.line()).isEqualTo("PUT /images/profiles/1/a.jpg");
		assertThat(request.body()).containsExactly(1, 2, 3);   // aws-chunked로 감싸지 않은 원본 그대로
		assertThat(request.headers().getFirst("Content-Type")).isEqualTo("image/jpeg");
		assertThat(request.headers().getFirst("Cache-Control")).isEqualTo("public, max-age=86400");
		assertThat(request.headers().getFirst("Authorization")).contains("/auto/s3/aws4_request");
	}

	@Test
	void 지울_때_실패해도_예외를_던지지_않고_올릴_때_실패하면_503() {
		storage.delete("profiles/1/a.jpg");
		assertThat(received.getFirst().line()).isEqualTo("DELETE /images/profiles/1/a.jpg");

		status = 403;
		assertThatCode(() -> storage.delete("profiles/1/a.jpg")).doesNotThrowAnyException();
		assertThatThrownBy(() -> storage.putJpeg("profiles/1/a.jpg", new byte[] {1})).isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode()).isEqualTo(ErrorCode.EXTERNAL_API_UNAVAILABLE);
	}

	@Test
	void 우리_저장소_주소만_파일_경로로_바꾼다() {
		assertThat(storage.keyOf("https://img.test/profiles/1/a.jpg")).contains("profiles/1/a.jpg");
		assertThat(storage.keyOf("https://img.test.evil.com/profiles/1/a.jpg")).isEmpty();
		assertThat(storage.keyOf(null)).isEmpty();
	}
}
