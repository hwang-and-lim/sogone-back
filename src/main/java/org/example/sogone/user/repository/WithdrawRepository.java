package org.example.sogone.user.repository;

import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 탈퇴 처리 (API 문서 2-7) */
@Repository
@RequiredArgsConstructor
public class WithdrawRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** 상태 DELETED, 닉네임 "탈퇴한 사용자_{id}", 소개·사진 비움 (별점·리뷰·글은 남고 작성자만 이렇게 보인다) */
	public void markDeleted(Long userId) {
		jdbc.update("""
				UPDATE users SET
					status            = 'DELETED',
					deleted_at        = now(),
					nickname          = '탈퇴한 사용자_' || id,
					bio               = NULL,
					profile_image_url = NULL,
					updated_at        = now()
				WHERE id = :userId
				""",
			Map.of("userId", userId));
	}

	public void deleteSessions(Long userId) {
		jdbc.update("DELETE FROM user_sessions WHERE user_id = :userId", Map.of("userId", userId));
	}

	/**
	 * 로그인 수단의 이메일·비밀번호를 비운다 → 같은 이메일·같은 소셜 계정으로 다시 가입할 수 있다.
	 * - provider_user_id(이메일 또는 소셜 계정 id)를 행마다 다른 값으로 바꿔 UNIQUE를 비운다
	 * - LOCAL 행은 CHECK(LOCAL이면 password_hash NOT NULL) 때문에 NULL 대신 어떤 비밀번호와도 맞지 않는 값을 넣는다
	 */
	public void clearAuthProviders(Long userId) {
		jdbc.update("""
				UPDATE user_auth_providers SET
					provider_user_id  = 'withdrawn:' || id,
					email             = NULL,
					email_verified_at = NULL,
					password_hash     = CASE WHEN provider = 'LOCAL' THEN '!withdrawn' ELSE NULL END
				WHERE user_id = :userId
				""",
			Map.of("userId", userId));
	}
}
