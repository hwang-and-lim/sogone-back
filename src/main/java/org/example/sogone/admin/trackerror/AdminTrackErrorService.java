package org.example.sogone.admin.trackerror;

import java.util.LinkedHashSet;
import java.util.List;

import org.example.sogone.admin.audit.AuditAction;
import org.example.sogone.admin.audit.AuditLogger;
import org.example.sogone.admin.trackerror.AdminTrackErrorRepository.TrackInfo;
import org.example.sogone.admin.trackerror.TrackErrorDtos.ResolveRequest;
import org.example.sogone.admin.trackerror.TrackErrorDtos.ResolveResponse;
import org.example.sogone.admin.trackerror.TrackErrorDtos.TrackErrorGroup;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.notification.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 곡 정보 오류 신고 처리 (API 문서 16-8) */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminTrackErrorService {
	private final AdminTrackErrorRepository adminTrackErrorRepository;
	private final AuditLogger auditLogger;
	private final NotificationService notificationService;
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;
	private final TransactionTemplate transactionTemplate;

	/** @param status PENDING(처리 전) · DONE(처리 끝) */
	public PageResponse<TrackErrorGroup> list(String status, int page, int size) {
		if (page < 0 || size < 1 || !("PENDING".equals(status) || "DONE".equals(status))) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int pageSize = Math.min(size, PageResponse.MAX_SIZE);
		List<String> statuses = "DONE".equals(status) ? AdminTrackErrorRepository.DONE : AdminTrackErrorRepository.OPEN;
		return PageResponse.of(adminTrackErrorRepository.findGroups(statuses, pageSize, (long)page * pageSize), page,
			pageSize, adminTrackErrorRepository.countGroups(statuses));
	}

	/**
	 * 그 곡의 처리 전 신고를 모두 닫는다. FIXED면 신고자들에게 알림.
	 * resync는 Apple 호출이라 트랜잭션이 끝난 뒤에 하고, 실패해도 처리 결과는 그대로 둔다
	 */
	public ResolveResponse resolve(Long adminId, Long trackId, ResolveRequest request) {
		TrackInfo track = adminTrackErrorRepository.findTrack(trackId)
			.orElseThrow(() -> new BusinessException(ErrorCode.TRACK_NOT_FOUND));
		Integer handled = transactionTemplate.execute(status -> {
			List<Long> reporters = adminTrackErrorRepository.lockPendingReporters(trackId);
			if (reporters.isEmpty()) {
				throw new BusinessException(ErrorCode.ALREADY_HANDLED);
			}
			int closed = adminTrackErrorRepository.closePending(trackId, request.status(), adminId);
			auditLogger.record(adminId, AuditAction.TRACK_ERROR_RESOLVE, "TRACK", trackId,
				AuditLogger.values("status", "PENDING", "reports", closed),
				AuditLogger.values("status", request.status(), "resync", request.resyncRequested()), request.memo());
			if ("FIXED".equals(request.status())) {
				new LinkedHashSet<>(reporters).forEach(reporter -> notificationService.notifySystem(reporter,
					NotificationType.TRACK_ERROR_FIXED, TargetType.TRACK, trackId,
					"신고해 주신 '" + track.title() + "' 곡 정보를 고쳤어요. 고마워요!"));
			}
			return closed;
		});
		boolean resynced = request.resyncRequested() && resync(track.appleId());
		return new ResolveResponse(trackId, request.status(), handled == null ? 0 : handled, resynced);
	}

	private boolean resync(String appleId) {
		try {
			return appleMusicClient.getTrack(appleId).map(catalogUpsertService::trackUpsert).isPresent();
		} catch (RuntimeException e) {
			log.warn("곡 정보 다시 받기 실패: appleId={}, {}", appleId, e.toString());
			return false;
		}
	}
}
