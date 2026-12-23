package org.example.sogone.notification.service;

import java.util.List;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.notification.dto.NotificationItem;
import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.notification.repository.NotificationRepository;
import org.example.sogone.user.repository.UserRelationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * 알림 (API 문서 13장). 다른 기능은 notify(...)만 부르면 된다.
 * - 자기 행동·차단 관계·탈퇴한 받는 사람이면 만들지 않는다
 * - 좋아요 알림은 같은 대상에 1시간 안에 다시 생기면 기존 알림을 갱신해 묶는다 ("민지님 외 3명이...")
 * - 새 알림은 outbox에 푸시 요청을 남긴다 (묶인 갱신은 푸시를 다시 보내지 않음)
 * 부르는 쪽 트랜잭션 안에서 함께 저장된다 (좋아요가 롤백되면 알림도 없음)
 */
@Service
@RequiredArgsConstructor
public class NotificationService {
	private final NotificationRepository notificationRepository;
	private final UserRelationRepository userRelationRepository;

	/**
	 * 사용자 행동 알림.
	 * @param phrase "회원님의 글을 좋아해요"처럼 행동한 사람 이름 뒤에 붙는 말
	 */
	@Transactional
	public void notify(Long recipientId, NotificationType type, Long actorId, TargetType targetType, Long targetId,
		String phrase) {
		if (recipientId.equals(actorId)
			|| userRelationRepository.isBlocking(recipientId, actorId)
			|| userRelationRepository.isBlocking(actorId, recipientId)
			|| !userRelationRepository.isActiveUser(recipientId)) {
			return;
		}
		String nickname = notificationRepository.findActiveNickname(actorId).orElse(null);
		if (nickname == null) {
			return;
		}

		if (type.grouped()) {
			var grouped = notificationRepository.findGroupable(recipientId, type, targetType, targetId);
			if (grouped.isPresent()) {
				int count = grouped.get().actorCount() + (actorId.equals(grouped.get().actorId()) ? 0 : 1);
				notificationRepository.regroup(grouped.get().id(), actorId, count, message(nickname, count, phrase));
				return;
			}
		}
		Long id = notificationRepository.insert(recipientId, type, actorId, targetType, targetId,
			message(nickname, 1, phrase));
		notificationRepository.addPushEvent(id, recipientId, type);
	}

	/** 운영 알림 (신고 결과·제재·곡 오류 수정·태그 승격·공지). 행동한 사람 없음 */
	@Transactional
	public void notifySystem(Long recipientId, NotificationType type, TargetType targetType, Long targetId,
		String message) {
		if (!userRelationRepository.isActiveUser(recipientId)) {
			return;
		}
		Long id = notificationRepository.insert(recipientId, type, null, targetType, targetId, message);
		notificationRepository.addPushEvent(id, recipientId, type);
	}

	public PageResponse<NotificationItem> getNotifications(Long userId, int page, int size) {
		if (page < 0 || size < 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int pageSize = Math.min(size, PageResponse.MAX_SIZE);
		List<NotificationItem> items = notificationRepository.findPage(userId, pageSize, (long)page * pageSize);
		return PageResponse.of(items, page, pageSize, notificationRepository.count(userId));
	}

	public long countUnread(Long userId) {
		return notificationRepository.countUnread(userId);
	}

	@Transactional
	public void markRead(Long userId, Long id) {
		if (!notificationRepository.markRead(userId, id)) {
			throw new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND);
		}
	}

	@Transactional
	public void markAllRead(Long userId) {
		notificationRepository.markAllRead(userId);
	}

	static String message(String nickname, int actorCount, String phrase) {
		return actorCount <= 1
			? "%s님이 %s".formatted(nickname, phrase)
			: "%s님 외 %d명이 %s".formatted(nickname, actorCount - 1, phrase);
	}
}
