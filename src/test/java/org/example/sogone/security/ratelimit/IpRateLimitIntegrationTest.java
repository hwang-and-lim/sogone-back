package org.example.sogone.security.ratelimit;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class IpRateLimitIntegrationTest extends IntegrationTestSupport {
	private static final int TEST_LIMIT = 100000;   // IntegrationTestSupport의 app.ip-rate-limit.*.max

	/** 테스트끼리 카운터가 겹치지 않는 IP */
	private final String ip = randomIp();

	private static String randomIp() {
		ThreadLocalRandom random = ThreadLocalRandom.current();
		return "10.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(1, 255));
	}

	private ResultActions request(String method, String path, String ip) throws Exception {
		return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
			.request(HttpMethod.valueOf(method), path)
			.header(ClientIpResolver.CLIENT_IP_HEADER, ip)
			.contentType(MediaType.APPLICATION_JSON).content("{}"));
	}

	private void fill(String name, String ip, int count) {
		redisTemplate.opsForValue().set("rate:ip:" + name + ":" + ip, String.valueOf(count), Duration.ofMinutes(5));
	}

	@ParameterizedTest
	@CsvSource({
		"login, POST, /api/auth/login",
		"social, POST, /api/auth/social/kakao",
		"send-code, POST, /api/auth/email/send-code",
		"verify-code, POST, /api/auth/email/verify",
		"password-forgot, POST, /api/auth/password/forgot",
		"password-confirm, POST, /api/auth/password/forgot/confirm",
		"search, GET, /api/search"
	})
	@DisplayName("한도까지는 통과하고, 넘으면 429와 Retry-After를 준다. 다른 IP는 영향이 없다")
	void limitPerIp(String name, String method, String path) throws Exception {
		fill(name, ip, TEST_LIMIT - 1);

		// 빈 요청이라 400이지만 제한에는 걸리지 않는다
		request(method, path, ip).andExpect(status().isBadRequest());

		String retryAfter = request(method, path, ip)
			.andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.success").value(false))
			.andReturn().getResponse().getHeader(HttpHeaders.RETRY_AFTER);
		assertThat(Long.parseLong(retryAfter)).isBetween(1L, 300L);

		request(method, path, randomIp()).andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("API마다 따로 센다")
	void separateCounters() throws Exception {
		fill("login", ip, TEST_LIMIT);

		request("POST", "/api/auth/login", ip).andExpect(status().isTooManyRequests());
		request("POST", "/api/auth/email/verify", ip).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/genres").header(ClientIpResolver.CLIENT_IP_HEADER, ip)).andExpect(status().isOk());
	}

	@Test
	@DisplayName("첫 요청에서 창(만료 시간)이 정해진다")
	void windowStarts() throws Exception {
		request("POST", "/api/auth/login", ip);

		assertThat(redisTemplate.opsForValue().get("rate:ip:login:" + ip)).isEqualTo("1");
		assertThat(redisTemplate.getExpire("rate:ip:login:" + ip)).isBetween(590L, 600L);
	}

	@Test
	@DisplayName("운영 기본 한도 (테스트에서는 크게 바꿔 쓰므로 설정 파일을 직접 확인)")
	void defaultLimits() throws Exception {
		List<PropertySource<?>> yaml = new YamlPropertySourceLoader()
			.load("application", new ClassPathResource("application.yaml"));

		assertThat(List.of("login", "social", "send-code", "verify-code", "search"))
			.extracting(name -> String.valueOf(yaml.getFirst().getProperty("app.ip-rate-limit." + name + ".max")))
			.containsExactly("30", "30", "20", "30", "120");
	}
}
