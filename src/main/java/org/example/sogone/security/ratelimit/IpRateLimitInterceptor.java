package org.example.sogone.security.ratelimit;

import org.example.sogone.redis.FixedWindowRateLimiter;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/** 컨트롤러 실행 전에 IP별 요청 수를 센다. 한도를 넘으면 RateLimitedException → 429 */
@RequiredArgsConstructor
class IpRateLimitInterceptor implements HandlerInterceptor {
	private final FixedWindowRateLimiter rateLimiter;
	private final String name;
	private final IpRateLimitProperties.Rule rule;

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		rateLimiter.check("rate:ip:" + name + ":" + ClientIpResolver.resolve(request), rule.max(), rule.window());
		return true;
	}
}
