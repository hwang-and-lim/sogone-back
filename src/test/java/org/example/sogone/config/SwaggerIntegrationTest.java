package org.example.sogone.config;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import io.swagger.v3.oas.annotations.Operation;
import tools.jackson.databind.JsonNode;

class SwaggerIntegrationTest extends IntegrationTestSupport {
	@Autowired
	private RequestMappingHandlerMapping handlerMapping;

	@Test
	void api_docs에_모든_API가_요약과_함께_나오고_JWT_인증이_등록된다() throws Exception {
		String body = mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		JsonNode docs = objectMapper.readTree(body);

		assertThat(docs.path("info").path("title").asString()).isEqualTo("소곤 API");
		JsonNode scheme = docs.path("components").path("securitySchemes").path(OpenApiConfig.BEARER);
		assertThat(scheme.path("scheme").asString()).isEqualTo("bearer");
		assertThat(scheme.path("bearerFormat").asString()).isEqualTo("JWT");

		// 문서의 operation 수 = /api 컨트롤러 메서드 수, 모두 summary·tag가 있다
		List<String> withoutSummary = new ArrayList<>();
		int operations = 0;
		for (Map.Entry<String, JsonNode> path : docs.path("paths").properties()) {
			for (Map.Entry<String, JsonNode> op : path.getValue().properties()) {
				operations++;
				if (op.getValue().path("summary").asString("").isBlank() || op.getValue().path("tags").isEmpty()) {
					withoutSummary.add(op.getKey() + " " + path.getKey());
				}
			}
		}
		assertThat(withoutSummary).isEmpty();
		assertThat(operations).isEqualTo(apiHandlerCount());

		// @AuthenticationPrincipal은 요청 파라미터로 나오지 않는다
		JsonNode me = docs.path("paths").path("/api/me").path("get");
		assertThat(me.path("parameters").isMissingNode() || me.path("parameters").isEmpty()).isTrue();
	}

	@Test
	void swagger_ui는_로그인_없이_열린다() throws Exception {
		mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
	}

	/** /api로 시작하는 컨트롤러 메서드 수 (메서드 하나에 HTTP 메서드 하나) */
	private int apiHandlerCount() {
		int count = 0;
		for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
			boolean api = entry.getKey().getPatternValues().stream().anyMatch(p -> p.startsWith("/api/"));
			if (api) {
				assertThat(entry.getValue().hasMethodAnnotation(Operation.class))
					.as(entry.getKey().toString()).isTrue();
				count++;
			}
		}
		return count;
	}
}
