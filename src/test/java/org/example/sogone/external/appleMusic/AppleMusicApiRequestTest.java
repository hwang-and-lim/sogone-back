package org.example.sogone.external.appleMusic;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * AppleMusicApi(HTTP Interface)가 Apple 문서대로 요청을 만드는지 확인.
 * 실제 Apple 대신 MockRestServiceServer가 요청을 받아 URL·헤더를 검사한다.
 */
class AppleMusicApiRequestTest {

	private static final String BASE_URL = "https://api.music.apple.com";
	private static final String TOKEN = "test-developer-token";

	private MockRestServiceServer server;
	private AppleMusicApi api;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder()
			.baseUrl(BASE_URL)
			.requestInterceptor((request, body, execution) -> {   // AppleMusicConfig의 토큰 인터셉터와 같은 동작
				request.getHeaders().setBearerAuth(TOKEN);
				return execution.execute(request, body);
			});
		server = MockRestServiceServer.bindTo(builder).build();

		api = new AppleMusicConfig().appleMusicApi(builder.build());
	}

	@Test
	void 곡_조회는_songs_경로로_요청한다() {
		// 쿼리 값의 쉼표는 RestClient가 %2C로 인코딩한다 (Apple 서버가 디코딩하므로 동작은 같음)
		server.expect(requestTo(BASE_URL + "/v1/catalog/kr/songs/1440857799?include=albums%2Cartists&l=ko-KR"))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
			.andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

		api.track("kr", "1440857799", "albums,artists", "ko-KR");

		server.verify();
	}

	@Test
	void 여러_곡은_ids로_한_번에_요청한다() {
		server.expect(requestTo(BASE_URL + "/v1/catalog/kr/songs?ids=1%2C2&include=albums%2Cartists&l=ko-KR"))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

		api.tracks("kr", "1,2", "albums,artists", "ko-KR");

		server.verify();
	}

	@Test
	void 검색은_offset이_없으면_쿼리에서_뺀다() {
		server.expect(requestTo(BASE_URL + "/v1/catalog/kr/search?term=newjeans&types=songs&limit=5&l=ko-KR"))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
			.andRespond(withSuccess("{\"results\":{}}", MediaType.APPLICATION_JSON));

		api.search("kr", "newjeans", "songs", 5, null, "ko-KR");

		server.verify();
	}
}
