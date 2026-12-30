package org.example.sogone.security.ratelimit;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;

import org.example.sogone.redis.FixedWindowRateLimiter;
import org.example.sogone.redis.RedisSingleDataService;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.mock.web.MockHttpServletRequest;

class PasswordAttemptLimiterTest {

	@Test
	void Redis_장애여도_횟수_초기화가_예외를_던지지_않는다() {
		RedisSingleDataService redis = mock(RedisSingleDataService.class);
		willThrow(new RedisConnectionFailureException("down")).given(redis).deleteSingleData(anyString());
		var limiter = new PasswordAttemptLimiter(mock(FixedWindowRateLimiter.class), redis, new MockHttpServletRequest());

		assertThatCode(() -> limiter.reset(1L)).doesNotThrowAnyException();
	}
}
