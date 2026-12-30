package org.example.sogone.security.ratelimit;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** IP당 요청 제한 (application.yml의 app.ip-rate-limit) */
@ConfigurationProperties("app.ip-rate-limit")
public record IpRateLimitProperties(Rule login, Rule social, Rule sendCode, Rule verifyCode, Rule search) {

	/** window 동안 IP 하나가 보낼 수 있는 요청 수 */
	public record Rule(int max, Duration window) {
	}
}
