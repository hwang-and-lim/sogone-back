package org.example.sogone.security.ratelimit;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.HexFormat;

import jakarta.servlet.http.HttpServletRequest;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 요청 제한에 쓸 사용자 IP.
 * 운영에서는 Cloudflare Tunnel을 거쳐 오므로 연결 IP가 모두 같다. Cloudflare가 직접 채우는 CF-Connecting-IP를 쓴다
 * (사용자가 보낸 값은 Cloudflare가 덮어쓴다). 앱 포트를 외부에 직접 열면 이 헤더를 속일 수 있으니 열지 않는다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ClientIpResolver {
	static final String CLIENT_IP_HEADER = "CF-Connecting-IP";
	private static final int IPV6_PREFIX_BYTES = 8;

	static String resolve(HttpServletRequest request) {
		String header = request.getHeader(CLIENT_IP_HEADER);
		if (header != null) {
			try {
				return normalize(header.trim());
			} catch (IllegalArgumentException e) {
				// IP 형식이 아니면 연결 IP로 센다
			}
		}
		return request.getRemoteAddr();
	}

	/** IPv6는 한 사용자가 /64 안에서 주소를 바꿀 수 있어 앞 64비트로 묶는다 */
	private static String normalize(String ip) {
		InetAddress address = InetAddress.ofLiteral(ip);
		if (address instanceof Inet6Address) {
			byte[] prefix = Arrays.copyOf(address.getAddress(), IPV6_PREFIX_BYTES);
			return HexFormat.of().formatHex(prefix) + "/64";
		}
		return address.getHostAddress();
	}
}
