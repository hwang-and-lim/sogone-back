package org.example.sogone.auth.entity;

import static org.assertj.core.api.Assertions.*;

import org.example.sogone.util.EmailNormalizer;
import org.junit.jupiter.api.Test;

class UserAuthProviderTest {

	@Test
	void 이메일은_소문자로_정규화된다() {
		assertThat(EmailNormalizer.normalizeEmail("  A@Test.COM ")).isEqualTo("a@test.com");
	}
}
