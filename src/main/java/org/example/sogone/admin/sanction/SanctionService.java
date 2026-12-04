package org.example.sogone.admin.sanction;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import org.example.sogone.admin.audit.AuditAction;
import org.example.sogone.admin.audit.AuditLogger;
import org.example.sogone.admin.sanction.SanctionRepository.UserState;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.notification.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * 이용 제한·경고 (API 문서 16-5). 신고 처리(REMOVE_AND_SANCTION)와 사용자 관리에서 함께 쓴다.
 * 적용하면 SANCTION 알림, RESTRICTED면 모든 세션 삭제, 작업 기록 SANCTION_APPLY
 */
@Service
@RequiredArgsConstructor
public class SanctionService {
	static final Set<Integer> RESTRICT_DAYS = Set.of(1, 7, 30);
	private static final int MESSAGE_MAX = 200;

	private final SanctionRepository sanctionRepository;
	private final AuditLogger auditLogger;
	private final NotificationService notificationService;

	@Transactional
	public SanctionResponse apply(Long adminId, Long userId, SanctionRequest request) {
		SanctionAction action = request.action();
		if (action == SanctionAction.LIFTED
			|| action == SanctionAction.RESTRICTED
			&& (request.durationDays() == null || !RESTRICT_DAYS.contains(request.durationDays()))) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (request.reportId() != null && !sanctionRepository.reportExists(request.reportId())) {
			throw new BusinessException(ErrorCode.REPORT_NOT_FOUND);
		}
		UserState before = sanctionRepository.lockUser(userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		String reason = request.reason().strip();
		Instant now = Instant.now();

		if (action == SanctionAction.PERMANENT) {
			Long id = sanctionRepository.insert(userId, action, null, null, null, reason, request.internalMemo(),
				request.reportId(), adminId);
			auditLogger.record(adminId, AuditAction.SANCTION_APPLY, "USER", userId, state(before),
				AuditLogger.values("action", action.name(), "sanctionId", id, "status", SanctionResponse.PENDING_APPROVAL),
				request.internalMemo());
			return new SanctionResponse(id, SanctionResponse.PENDING_APPROVAL);
		}

		Integer days = action == SanctionAction.RESTRICTED ? request.durationDays() : null;
		Instant until = days == null ? null : now.plus(Duration.ofDays(days));
		Long id = sanctionRepository.insert(userId, action, days, now, until, reason, request.internalMemo(),
			request.reportId(), adminId);
		UserState after = before;
		if (action == SanctionAction.RESTRICTED) {
			sanctionRepository.restrict(userId, until);
			sanctionRepository.deleteSessions(userId);
			after = new UserState("RESTRICTED", until);
		}
		auditLogger.record(adminId, AuditAction.SANCTION_APPLY, "USER", userId, state(before),
			withAction(state(after), action, id), request.internalMemo());
		notify(userId, id, message(action, days, reason));
		return new SanctionResponse(id, SanctionResponse.APPLIED);
	}

	/** 영구 제한 2차 승인: 요청한 운영자와 다른 운영자만 */
	@Transactional
	public SanctionResponse approve(Long adminId, Long sanctionId) {
		SanctionRepository.PendingPermanent pending = sanctionRepository.lockPermanent(sanctionId)
			.orElseThrow(() -> new BusinessException(ErrorCode.SANCTION_NOT_FOUND));
		if (pending.approvedBy() != null) {
			throw new BusinessException(ErrorCode.ALREADY_HANDLED);
		}
		if (pending.createdBy().equals(adminId)) {
			throw new BusinessException(ErrorCode.SAME_ADMIN);
		}
		UserState before = sanctionRepository.lockUser(pending.userId())
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		sanctionRepository.approve(sanctionId, adminId);
		sanctionRepository.restrict(pending.userId(), null);
		sanctionRepository.deleteSessions(pending.userId());
		auditLogger.record(adminId, AuditAction.SANCTION_APPLY, "USER", pending.userId(), state(before),
			withAction(state(new UserState("RESTRICTED", null)), SanctionAction.PERMANENT, sanctionId), "영구 제한 승인");
		notify(pending.userId(), sanctionId, message(SanctionAction.PERMANENT, null, pending.reason()));
		return new SanctionResponse(sanctionId, SanctionResponse.APPLIED);
	}

	/** 제한 해제: LIFTED 기록 + ACTIVE. 제한 중이 아니면 400 */
	@Transactional
	public SanctionResponse lift(Long adminId, Long userId, String reason) {
		UserState before = sanctionRepository.lockUser(userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		if (!"RESTRICTED".equals(before.status())) {
			throw new BusinessException(ErrorCode.NOT_RESTRICTED);
		}
		Long id = sanctionRepository.insert(userId, SanctionAction.LIFTED, null, Instant.now(), null, reason.strip(),
			null, null, adminId);
		sanctionRepository.activate(userId);
		auditLogger.record(adminId, AuditAction.SANCTION_LIFT, "USER", userId, state(before),
			withAction(state(new UserState("ACTIVE", null)), SanctionAction.LIFTED, id), reason.strip());
		notify(userId, id, message(SanctionAction.LIFTED, null, reason));
		return new SanctionResponse(id, SanctionResponse.APPLIED);
	}

	/** 사용자에게 제재 알림 (영구 제한은 승인될 때) */
	public void notify(Long userId, Long sanctionId, String message) {
		notificationService.notifySystem(userId, NotificationType.SANCTION, TargetType.USER, userId,
			message.length() <= MESSAGE_MAX ? message : message.substring(0, MESSAGE_MAX - 1) + "…");
	}

	public static String message(SanctionAction action, Integer days, String reason) {
		return switch (action) {
			case WARNING -> "운영 정책 위반으로 경고를 받았어요. 사유: " + reason;
			case CONTENT_REMOVED -> "운영 정책에 따라 회원님의 콘텐츠가 삭제됐어요. 사유: " + reason;
			case RESTRICTED -> days + "일 동안 글·댓글·리뷰 작성과 좋아요가 제한돼요. 사유: " + reason;
			case PERMANENT -> "운영 정책 위반으로 이용이 영구 제한됐어요. 사유: " + reason;
			case LIFTED -> "이용 제한이 해제됐어요.";
		};
	}

	public static java.util.Map<String, Object> state(UserState state) {
		return AuditLogger.values("status", state.status(),
			"restrictedUntil", state.restrictedUntil() == null ? null : state.restrictedUntil().toString());
	}

	private static java.util.Map<String, Object> withAction(java.util.Map<String, Object> after, SanctionAction action,
		Long sanctionId) {
		after.put("action", action.name());
		after.put("sanctionId", sanctionId);
		return after;
	}
}
