package org.example.sogone.user.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.user.dto.BlockedUserItem;
import org.example.sogone.user.dto.FollowUserItem;
import org.example.sogone.user.dto.UserProfileResponse;
import org.example.sogone.user.repository.UserRelationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.notification.service.NotificationService;

import lombok.RequiredArgsConstructor;

/** 사용자 프로필·팔로우 (API 문서 4-1, 4-5, 4-6) */
@Service
@RequiredArgsConstructor
public class UserRelationService {
	private final UserRelationRepository userRelationRepository;
	private final NotificationService notificationService;

	/** 탈퇴한 사용자, 나를 차단한 사용자의 프로필은 404 */
	@Transactional(readOnly = true)
	public UserProfileResponse getProfile(Long userId, Long viewerId) {
		if (userRelationRepository.isBlocking(userId, viewerId)) {
			throw new BusinessException(ErrorCode.USER_NOT_FOUND);
		}
		return userRelationRepository.findProfile(userId, viewerId)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
	}

	/** 팔로우. 이미 팔로우 중이어도 성공. 팔로우 알림(FOLLOW)은 알림 기능(#58)에서 연결 */
	@Transactional
	public void follow(Long me, Long target) {
		if (me.equals(target)) {
			throw new BusinessException(ErrorCode.CANNOT_FOLLOW_SELF);
		}
		if (!userRelationRepository.isActiveUser(target)) {
			throw new BusinessException(ErrorCode.USER_NOT_FOUND);
		}
		if (userRelationRepository.isBlocking(me, target) || userRelationRepository.isBlocking(target, me)) {
			throw new BusinessException(ErrorCode.BLOCKED_USER);
		}
		if (userRelationRepository.follow(me, target)) {
			notificationService.notify(target, NotificationType.FOLLOW, me, TargetType.USER, me, "회원님을 팔로우해요");
		}
	}

	/** 팔로우 취소. 팔로우하지 않았어도 성공 */
	@Transactional
	public void unfollow(Long me, Long target) {
		userRelationRepository.unfollow(me, target);
	}

	/**
	 * 차단 (API 문서 4-7): 서로 팔로우 중이었다면 양쪽 팔로우를 모두 지운다 (팔로워 수도 함께).
	 * 상대에게는 알리지 않는다. 이미 차단했어도 성공
	 */
	@Transactional
	public void block(Long me, Long target) {
		if (me.equals(target)) {
			throw new BusinessException(ErrorCode.CANNOT_BLOCK_SELF);
		}
		if (!userRelationRepository.isActiveUser(target)) {
			throw new BusinessException(ErrorCode.USER_NOT_FOUND);
		}
		userRelationRepository.block(me, target);
		userRelationRepository.unfollow(me, target);
		userRelationRepository.unfollow(target, me);
	}

	/** 차단 해제. 차단하지 않았어도 성공 (지운 팔로우는 되살리지 않는다) */
	@Transactional
	public void unblock(Long me, Long target) {
		userRelationRepository.unblock(me, target);
	}

	@Transactional(readOnly = true)
	public PageResponse<BlockedUserItem> getBlockedUsers(Long me, int page, int size) {
		if (page < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int safeSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
		return PageResponse.of(userRelationRepository.findBlockedUsers(me, safeSize, (long)page * safeSize),
			page, safeSize, userRelationRepository.countBlockedUsers(me));
	}

	@Transactional(readOnly = true)
	public PageResponse<FollowUserItem> getFollowUsers(Long userId, boolean followers, Long viewerId, int page, int size) {
		if (page < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (!userRelationRepository.isActiveUser(userId) || userRelationRepository.isBlocking(userId, viewerId)) {
			throw new BusinessException(ErrorCode.USER_NOT_FOUND);
		}
		int safeSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
		return PageResponse.of(
			userRelationRepository.findFollowUsers(userId, followers, viewerId, safeSize, (long)page * safeSize),
			page, safeSize, userRelationRepository.countFollowUsers(userId, followers, viewerId));
	}
}
