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

	@Modifying(clearAutomatically = true)
	@Query("delete from UserSession s where s.user.id = :userId")
	void deleteAllByUserId(Long userId);

	Long user(User user);
}
