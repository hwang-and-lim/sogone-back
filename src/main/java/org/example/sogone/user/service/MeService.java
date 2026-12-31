package org.example.sogone.user.service;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.example.sogone.auth.entity.UserAuthProvider;
import org.example.sogone.auth.entity.type.Provider;
import org.example.sogone.auth.repository.UserAuthProviderRepository;
import org.example.sogone.auth.repository.UserSessionRepository;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.security.ratelimit.PasswordAttemptLimiter;
import org.example.sogone.user.dto.MeResponse;
import org.example.sogone.user.dto.PasswordChangeRequest;
import org.example.sogone.user.dto.ProfileUpdateRequest;
import org.example.sogone.user.dto.PushSettings;
import org.example.sogone.user.dto.WithdrawRequest;
import org.example.sogone.user.repository.MeQueryRepository;
import org.example.sogone.user.repository.WithdrawRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 내 정보·프로필·비밀번호·알림 설정 (API 문서 2-1 ~ 2-5) */
@Slf4j
@Service
@RequiredArgsConstructor
public class MeService {
	private static final Pattern NICKNAME = Pattern.compile("^[가-힣A-Za-z0-9_]{2,20}$");
	private static final int MAX_BIO = 150;
	private static final int MAX_IMAGE_URL = 2048;

	private final MeQueryRepository meQueryRepository;
	private final UserAuthProviderRepository authProviderRepository;
	private final UserSessionRepository userSessionRepository;
	private final PasswordEncoder passwordEncoder;
	private final PasswordAttemptLimiter passwordAttemptLimiter;
	private final WithdrawRepository withdrawRepository;
	private final AppleAccountUnlinker appleAccountUnlinker;
	private final ProfileImageService profileImageService;

	@Transactional(readOnly = true)
	public MeResponse getMe(Long userId) {
		return meQueryRepository.findMe(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
	}

	/** 보낸 필드만 바꾼다 */
	@Transactional
	public MeResponse updateProfile(Long userId, ProfileUpdateRequest request) {
		String nickname = request.nickname() == null ? null : request.nickname().strip();
		if (nickname != null) {
			if (!NICKNAME.matcher(nickname).matches()) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
			if (meQueryRepository.isNicknameTakenByOther(userId, nickname)) {
				throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME);
			}
		}

		String bio = request.bio() == null ? null : request.bio().strip();
		if (bio != null && bio.codePointCount(0, bio.length()) > MAX_BIO) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		String image = request.profileImageUrl() == null ? null : request.profileImageUrl().strip();
		if (image != null && (image.length() > MAX_IMAGE_URL
			|| (!image.isEmpty() && !image.startsWith("https://") && !image.startsWith("http://")))) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		if (image != null) {
			String previous = meQueryRepository.findProfileImageUrl(userId);
			if (!image.equals(previous)) {
				profileImageService.deleteAfterCommit(userId, previous);
			}
		}
		meQueryRepository.updateProfile(userId, nickname,
			bio == null || bio.isEmpty() ? null : bio, "".equals(bio),
			image == null || image.isEmpty() ? null : image, "".equals(image));
		return getMe(userId);
	}

	/**
	 * 비밀번호 변경 (LOCAL만). 모든 기기의 세션을 지워 이 기기도 다시 로그인하게 한다
	 */
	@Transactional
	public void changePassword(Long userId, PasswordChangeRequest request) {
		UserAuthProvider local = authProviderRepository.findByUserIdAndProvider(userId, Provider.LOCAL)
			.orElseThrow(() -> new BusinessException(ErrorCode.NO_PASSWORD));
		passwordAttemptLimiter.check(local.getId());
		if (!passwordEncoder.matches(request.currentPassword(), local.getPasswordHash())) {
			throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
		}

		passwordAttemptLimiter.reset(local.getId());
		local.changePassword(passwordEncoder.encode(request.newPassword()));
		userSessionRepository.deleteAllByUserId(userId);
	}

	/**
	 * 탈퇴 (한 트랜잭션): 상태·닉네임 변경, 세션 삭제, 로그인 수단 이메일·비밀번호 비움.
	 * 별점·리뷰·글은 남기고 작성자를 "탈퇴한 사용자"로 표시한다
	 */
	@Transactional
	public void withdraw(Long userId, WithdrawRequest request) {
		List<UserAuthProvider> providers = authProviderRepository.findAllByUserId(userId);
		Optional<UserAuthProvider> local = providers.stream().filter(p -> p.getProvider() == Provider.LOCAL).findFirst();
		if (local.isPresent()) {
			if (request.password() == null || request.password().isBlank()) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
			if (!passwordEncoder.matches(request.password(), local.get().getPasswordHash())) {
				throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
			}
		}
		boolean hasApple = providers.stream().anyMatch(p -> p.getProvider() == Provider.APPLE);

		profileImageService.deleteAfterCommit(userId, meQueryRepository.findProfileImageUrl(userId));
		withdrawRepository.markDeleted(userId);
		withdrawRepository.deleteSessions(userId);
		withdrawRepository.clearAuthProviders(userId);
		log.info("탈퇴 userId={} reason={}", userId, request.reason());

		if (hasApple) {
			appleAccountUnlinker.unlink(userId);
		}
	}

	@Transactional
	public PushSettings updatePushSettings(Long userId, PushSettings settings) {
		meQueryRepository.updatePushSettings(userId, settings);
		return settings;
	}
}
