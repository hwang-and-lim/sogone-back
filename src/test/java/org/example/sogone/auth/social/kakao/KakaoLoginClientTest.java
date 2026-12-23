package org.example.sogone.auth.social.kakao;

import static org.assertj.core.api.Assertions.*;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.example.sogone.auth.dto.SocialLoginRequestDTO;
import org.example.sogone.auth.entity.type.Platform;
import org.example.sogone.auth.social.OAuthProperties;
import org.example.sogone.auth.social.SocialUserInfo;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.RestClient;

/** 카카오 서버로 나가는 요청을 가로채 가짜 응답을 주고, 토큰 교환에 쓴 redirect_uri를 확인한다. */
class KakaoLoginClientTest {
	private static final String PROD = "https://sogone.co.kr/oauth/redirect/kakao";
	private static final String LOCAL = "http://localhost:5173/oauth/redirect/kakao";

	private String tokenRequestBody;

	private final KakaoLoginClient client = new KakaoLoginClient(
		RestClient.builder().requestInterceptor((request, body, execution) -> {
			String json = switch (request.getURI().getPath()) {
				case "/oauth/token" -> {
					tokenRequestBody = URLDecoder.decode(new String(body, StandardCharsets.UTF_8), StandardCharsets.UTF_8);
					yield "{\"access_token\":\"kakao-token\"}";
				}
				case "/v1/user/access_token_info" -> "{\"id\":7,\"app_id\":1}";
				default -> "{\"id\":7}";
			};
			MockClientHttpResponse response = new MockClientHttpResponse(json.getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
			response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
			return response;
		}),
		new OAuthProperties(new OAuthProperties.Kakao(1L, "key", "secret", List.of(PROD, LOCAL)), null, null));

	@Test
	void 요청한_콜백_주소가_허용_목록에_있으면_그_주소로_토큰을_받는다() {
		SocialUserInfo info = client.getUserInfo(webRequest(LOCAL));

		assertThat(info.providerUserId()).isEqualTo("7");
		assertThat(tokenRequestBody).contains("redirect_uri=" + LOCAL).doesNotContain(PROD);
	}

	@Test
	void 콜백_주소를_보내지_않으면_첫_번째_주소를_쓴다() {
		client.getUserInfo(webRequest(null));

		assertThat(tokenRequestBody).contains("redirect_uri=" + PROD);
	}

	@Test
	void 허용하지_않은_콜백_주소는_카카오를_부르지_않고_400() {
		for (String uri : List.of("https://evil.example.com/oauth/redirect/kakao", PROD + "/", PROD + "?a=1")) {
			assertThatThrownBy(() -> client.getUserInfo(webRequest(uri)))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
		}
		assertThat(tokenRequestBody).isNull();
	}

	@Test
	void 앱처럼_token으로_로그인하면_콜백_주소를_쓰지_않는다() {
		client.getUserInfo(new SocialLoginRequestDTO("app-token", null, null, null, Platform.IOS));

		assertThat(tokenRequestBody).isNull();
	}

	@Test
	void 설정은_쉼표로_나눈_주소를_목록으로_읽는다() {
		OAuthProperties properties = new Binder(new MapConfigurationPropertySource(Map.of(
			"oauth.kakao.app-id", "1",
			"oauth.kakao.redirect-uris", PROD + ", " + LOCAL))).bind("oauth", OAuthProperties.class).get();

		assertThat(properties.kakao().redirectUris()).containsExactly(PROD, LOCAL);
	}

	private SocialLoginRequestDTO webRequest(String redirectUri) {
		return new SocialLoginRequestDTO(null, "code", redirectUri, null, Platform.WEB);
	}
}
