package org.example.sogone.auth.service;

import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;

import org.example.sogone.auth.component.NicknameGenerator;
import org.example.sogone.auth.dto.TokenPair;
import org.example.sogone.auth.entity.UserAuthProvider;
import org.example.sogone.auth.entity.type.Platform;
import org.example.sogone.auth.repository.UserAuthProviderRepository;
import org.example.sogone.auth.social.SocialUserInfo;
import org.example.sogone.user.entity.User;
import org.example.sogone.user.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SocialAccountService {
	private final UserAuthProviderRepository authProviderRepository;
	private final UserService userService;
	private final NicknameGenerator nicknameGenerator;
	private final SessionService sessionService;

	@Transactional
	public TokenPair loginOrSignup(SocialUserInfo info, Platform platform) {
		// 이미 연결된 소셜 계정
		Optional<UserAuthProvider> linked = authProviderRepository.findByProviderAndProviderUserId(info.provider(),
			info.providerUserId());
		if (linked.isPresent()) {
			linked.get().getUser().validateActive();

			return sessionService.createSession(linked.get().getUser(), platform);
		}

		// 연결 가능한 기존 계정 -> 없으면 신규 가입
		User user = findLinkableUser(info).orElseGet(() ->
			userService.save(nicknameGenerator.resolve(info.nickname())));

		authProviderRepository.save(UserAuthProvider.ofSocial(
			user, info.provider(), info.providerUserId(), info.email(), info.emailVerified(), Instant.now()));

		return sessionService.createSession(user, platform);
	}

	/**
	 * 같은 이메일의 기존 계정 (이메일 가입 포함). 양쪽 이메일이 모두 인증된 경우만 연결한다:
	 * 인증 안 된 이메일로 먼저 만든 계정에 다른 사람이 연결되는 것을 막는다. 여러 개면 온보딩을 마친 계정 먼저
	 */
	private Optional<User> findLinkableUser(SocialUserInfo info) {
		if (!info.emailVerified() || info.email() == null) {
			return Optional.empty();
		}

		Optional<User> linkable = authProviderRepository.findAllByEmail(info.email()).stream()
			.filter(UserAuthProvider::isEmailVerified)
			.map(UserAuthProvider::getUser)
			.min(Comparator.comparing(User::isNewUser).thenComparing(User::getId));
		linkable.ifPresent(User::validateActive);

		return linkable;
	}
}
