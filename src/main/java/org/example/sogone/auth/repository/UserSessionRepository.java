package org.example.sogone.auth.repository;

import java.util.Optional;

import org.example.sogone.auth.entity.UserSession;
import org.example.sogone.auth.entity.type.Platform;
import org.example.sogone.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserSessionRepository extends JpaRepository<UserSession, Long> {
	Optional<UserSession> findByRefreshTokenHash(String refreshTokenHash);

	void deleteUserSessionByUserAndPlatform(User user, Platform platform);

	// flushAutomatically: 지우기 전에 같은 트랜잭션의 변경(예: 비밀번호 변경)을 먼저 DB에 반영한다.
	// clearAutomatically만 있으면 반영 전에 영속성 컨텍스트를 비워 그 변경이 사라진다
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from UserSession s where s.user.id = :userId")
	void deleteAllByUserId(Long userId);
}
