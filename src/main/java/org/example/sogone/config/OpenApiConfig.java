package org.example.sogone.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * Swagger(OpenAPI) 문서 설정. /swagger-ui/index.html 에서 본다.
 * 운영에서는 SWAGGER_ENABLED=false 로 끈다
 */
@Configuration
public class OpenApiConfig {
	static final String BEARER = "bearerAuth";

	@Bean
	public OpenAPI sogoneOpenApi() {
		return new OpenAPI()
			.info(new Info()
				.title("소곤 API")
				.version("v1")
				.description("""
					음악 평가·추천 서비스 소곤의 API.
					- 응답은 { success, message, data } 껍데기로 오고, 실패하면 data.code로 구분해요.
					- 로그인이 필요한 API는 오른쪽 위 Authorize에 access token을 넣어 호출하세요.
					- 곡·앨범·아티스트는 주소에 Apple ID를 써요.
					- 별점은 1~10 정수로 주고받고, 평균(average)은 화면값 0.5~5.0이에요."""))
			.components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
				.type(SecurityScheme.Type.HTTP)
				.scheme("bearer")
				.bearerFormat("JWT")
				.description("로그인·재발급 응답의 accessToken (Bearer 없이 토큰만)")))
			.addSecurityItem(new SecurityRequirement().addList(BEARER));
	}
}
