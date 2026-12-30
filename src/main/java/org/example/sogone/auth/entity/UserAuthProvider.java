package org.example.sogone.auth.entity;

import java.time.Instant;

import org.example.sogone.auth.entity.type.Provider;
import org.example.sogone.global.common.BaseCreatedTimeEntity;
import org.example.sogone.user.entity.User;
import org.example.sogone.util.EmailNormalizer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Table(
	name = "user_auth_providers",
	uniqueConstraints = {
		@UniqueConstraint(
			name = "uq_user_auth_providers_provider_user",
			columnNames = {"provider", "provider_user_id"}
		)
	}
)
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserAuthProvider extends BaseCreatedTimeEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Provider provider;

	@Column(nullable = false, name = "provider_user_id")
	private String providerUserId;

	private String email;

	@Column(name = "password_hash")
	private String passwordHash;

	@Column(name = "password_changed_at")
	private Instant passwordChangedAt;

	@Column(name = "email_verified_at")
	private Instant emailVerifiedAt;

	@Builder
	private UserAuthProvider(
		User user,
		Provider provider,
		String providerUserId,
		String email,
		String passwordHash,
		Instant now,
		Instant emailVerifiedAt
	) {
		this.user = user;
		this.provider = provider;
		this.providerUserId = providerUserId;
		this.email = email;
		this.passwordHash = passwordHash;
		this.passwordChangedAt = passwordHash != null ? now : null;
		this.emailVerifiedAt = emailVerifiedAt;
	}

	// 로컬 회원 가입 (이메일 인증을 마친 뒤에만 가입하므로 인증 시각을 함께 기록)
	public static UserAuthProvider ofLocal(User user, String email, String passwordHash, Instant now) {
		String normalized = EmailNormalizer.normalizeEmail(email);
		return new UserAuthProvider(user, Provider.LOCAL, normalized, normalized, passwordHash, now, now);
	}

	// 소셜로그인 (제공자가 이메일을 인증한 경우에만 인증 시각 기록)
	public static UserAuthProvider ofSocial(User user, Provider provider, String providerUserId, String email,
		boolean emailVerified, Instant now) {
		return new UserAuthProvider(user, provider, providerUserId, email, null, null,
			emailVerified ? now : null);
	}

	public boolean isEmailVerified() {
		return emailVerifiedAt != null;
	}

	public void changePassword(String newPassword) {
		this.passwordHash = newPassword;
		this.passwordChangedAt = Instant.now();
	}
}
