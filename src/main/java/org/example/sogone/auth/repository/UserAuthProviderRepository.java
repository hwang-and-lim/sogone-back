package org.example.sogone.auth.repository;

import java.util.List;
import java.util.Optional;

import org.example.sogone.auth.entity.UserAuthProvider;
import org.example.sogone.auth.entity.type.Provider;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAuthProviderRepository extends JpaRepository<UserAuthProvider, Long> {
	Optional<UserAuthProvider> findByProviderAndProviderUserId(Provider provide, String providerUserId);

	boolean existsByProviderAndProviderUserId(Provider provider, String providerUserId);

	List<UserAuthProvider> findAllByEmail(String email);

	boolean existsByEmail(String email);

	Optional<UserAuthProvider> findByUserIdAndProvider(Long userId, Provider provider);

	List<UserAuthProvider> findAllByUserId(Long userId);
}
