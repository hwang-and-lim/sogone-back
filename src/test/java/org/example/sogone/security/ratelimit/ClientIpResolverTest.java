package org.example.sogone.security.ratelimit;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {

	private static String resolve(String header) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setRemoteAddr("10.0.0.1");
		if (header != null) {
			request.addHeader(ClientIpResolver.CLIENT_IP_HEADER, header);
		}
		return ClientIpResolver.resolve(request);
	}

	@Test
	@DisplayName("Cloudflare가 준 IP를 쓰고, 없으면 연결 IP를 쓴다")
	void headerOrRemoteAddr() {
		assertThat(resolve("203.0.113.7")).isEqualTo("203.0.113.7");
		assertThat(resolve(null)).isEqualTo("10.0.0.1");
	}

	@Test
	@DisplayName("IP 형식이 아닌 값은 무시한다")
	void invalidHeader() {
		assertThat(resolve("")).isEqualTo("10.0.0.1");
		assertThat(resolve("example.com")).isEqualTo("10.0.0.1");
		assertThat(resolve("1.1.1.1, 2.2.2.2")).isEqualTo("10.0.0.1");
	}

	@Test
	@DisplayName("IPv6는 앞 64비트가 같으면 같은 사용자로 본다")
	void ipv6Prefix() {
		assertThat(resolve("2001:db8:1:2::1")).isEqualTo(resolve("2001:db8:1:2:ffff:ffff:ffff:ffff"));
		assertThat(resolve("2001:db8:1:2::1")).isNotEqualTo(resolve("2001:db8:1:3::1"));
	}
}
