package org.example.sogone.security.ratelimit;

import org.example.sogone.redis.FixedWindowRateLimiter;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import lombok.RequiredArgsConstructor;

/** IP당 요청 제한을 적용할 API. 카운터는 API마다 따로 센다 */
@Configuration
@RequiredArgsConstructor
public class IpRateLimitConfig implements WebMvcConfigurer {
	private final FixedWindowRateLimiter rateLimiter;
	private final IpRateLimitProperties properties;

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		limit(registry, "login", properties.login(), "/api/auth/login");
		limit(registry, "social", properties.social(), "/api/auth/social/*");
		limit(registry, "send-code", properties.sendCode(), "/api/auth/email/send-code");
		limit(registry, "verify-code", properties.verifyCode(), "/api/auth/email/verify");
		limit(registry, "password-forgot", properties.sendCode(), "/api/auth/password/forgot");
		limit(registry, "password-confirm", properties.verifyCode(), "/api/auth/password/forgot/confirm");
		limit(registry, "search", properties.search(), "/api/search");
	}

	private void limit(InterceptorRegistry registry, String name, IpRateLimitProperties.Rule rule, String path) {
		registry.addInterceptor(new IpRateLimitInterceptor(rateLimiter, name, rule)).addPathPatterns(path);
	}
}
