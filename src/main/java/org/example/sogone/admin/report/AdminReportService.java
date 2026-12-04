package org.example.sogone.admin.report;

import java.util.List;

import org.example.sogone.admin.audit.AuditAction;
import org.example.sogone.admin.audit.AuditLogger;
import org.example.sogone.admin.report.AdminReportDtos.ReportDetail;
import org.example.sogone.admin.report.AdminReportDtos.ReportGroup;
import org.example.sogone.admin.report.AdminReportRepository.OpenReport;
import org.example.sogone.admin.report.AdminReportRepository.TargetRow;
import org.example.sogone.admin.sanction.SanctionRepository;
import org.example.sogone.admin.sanction.SanctionRequest;
import org.example.sogone.admin.sanction.SanctionResponse;
import org.example.sogone.admin.sanction.SanctionService;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.notification.service.NotificationService;
import org.example.sogone.report.dto.ReportTargetType;
import org.example.sogone.report.repository.ReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * 운영자 신고 관리 (API 문서 16-2, 16-3).
 * 처리하면 대상 상태·신고 상태를 바꾸고, 신고자에게 결과를 알리고, 작업 기록을 남긴다
 */
@Service
@RequiredArgsConstructor
public class AdminReportService {
	static final String DISMISSED = "DISMISSED";
	static final String ACTIONED = "ACTIONED";
	static final String DISMISS_MESSAGE = "신고하신 내용을 검토했지만 운영 정책 위반은 확인되지 않았어요.";
	static final String ACTION_MESSAGE = "신고하신 내용을 운영 정책에 따라 처리했어요. 알려 주셔서 고마워요.";

	private final AdminReportRepository adminReportRepository;
	private final ReportRepository reportRepository;
	private final SanctionRepository sanctionRepository;
	private final SanctionService sanctionService;
	private final NotificationService notificationService;
	private final AuditLogger auditLogger;

	/** @param status PENDING(처리 전, 블라인드 포함) · DONE */
	@Transactional(readOnly = true)
	public PageResponse<ReportGroup> list(String status, ReportTargetType targetType, int page, int size) {
		if (page < 0 || size < 1 || !("PENDING".equals(status) || "DONE".equals(status))) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int pageSize = Math.min(size, PageResponse.MAX_SIZE);
		List<String> statuses = "DONE".equals(status) ? AdminReportRepository.DONE : AdminReportRepository.OPEN;
		String type = targetType == null ? null : targetType.name();
		List<ReportGroup> groups = adminReportRepository.findGroups(statuses, type, pageSize, (long)page * pageSize)
			.stream().map(g -> {
				TargetRow target = adminReportRepository.findTarget(ReportTargetType.valueOf(g.targetType()),
					g.targetId()).orElse(null);
				return new ReportGroup(g.targetType(), g.targetId(), target == null ? null : target.preview(),
					target == null ? null : author(target.ownerId()), g.reportCount(), g.reasons(), g.status(),
					g.firstReportedAt());
			}).toList();
		return PageResponse.of(groups, page, pageSize, adminReportRepository.countGroups(statuses, type));
	}

	@Transactional(readOnly = true)
	public ReportDetail detail(ReportTargetType type, Long targetId) {
		if (!adminReportRepository.hasReports(type, targetId)) {
			throw new BusinessException(ErrorCode.REPORT_NOT_FOUND);
		}
		TargetRow target = adminReportRepository.findTarget(type, targetId)
			.orElseThrow(() -> new BusinessException(ErrorCode.REPORT_NOT_FOUND));
		return new ReportDetail(type.name(), targetId,
			new AdminReportDtos.Target(target.content(), target.status(), target.createdAt()),
			author(target.ownerId()), adminReportRepository.findReports(type, targetId),
			sanctionRepository.findHistory(target.ownerId()));
	}

	@Transactional
	public ResolveResponse resolve(Long adminId, ReportTargetType type, Long targetId, ResolveRequest request) {
		ReportDecision decision = request.decision();
		if (decision == ReportDecision.REMOVE_AND_SANCTION && request.sanction() == null
			|| decision == ReportDecision.REMOVE && type == ReportTargetType.USER) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		reportRepository.lockTarget(type, targetId);   // 새 신고·자동 블라인드와 겹치지 않게
		List<OpenReport> open = adminReportRepository.lockOpenReports(type, targetId);
		if (open.isEmpty()) {
			throw new BusinessException(adminReportRepository.hasReports(type, targetId)
				? ErrorCode.ALREADY_HANDLED : ErrorCode.REPORT_NOT_FOUND);
		}
		TargetRow target = adminReportRepository.findTarget(type, targetId)
			.orElseThrow(() -> new BusinessException(ErrorCode.REPORT_NOT_FOUND));

		boolean dismiss = decision == ReportDecision.DISMISS;
		String targetStatus = type == ReportTargetType.USER ? target.status()
			: dismiss ? ("BLINDED".equals(target.status()) ? "NORMAL" : target.status()) : "REMOVED";
		adminReportRepository.setTargetStatus(type, targetId, dismiss ? "NORMAL" : "REMOVED");
		String reportStatus = dismiss ? DISMISSED : ACTIONED;
		int closed = adminReportRepository.closeReports(type, targetId, reportStatus, adminId);

		auditLogger.record(adminId, dismiss ? AuditAction.REPORT_DISMISS : AuditAction.REPORT_RESOLVE, type.name(),
			targetId, AuditLogger.values("status", target.status()),
			AuditLogger.values("status", targetStatus, "decision", decision.name(), "reportStatus", reportStatus,
				"reportIds", open.stream().map(OpenReport::id).toList()),
			request.memo());

		SanctionResponse sanction = null;
		if (decision == ReportDecision.REMOVE_AND_SANCTION) {
			SanctionRequest s = request.sanction();
			sanction = sanctionService.apply(adminId, target.ownerId(),
				new SanctionRequest(s.action(), s.durationDays(), s.reason(), s.internalMemo(), open.getFirst().id()));
		}

		String message = dismiss ? DISMISS_MESSAGE : ACTION_MESSAGE;
		open.stream().map(OpenReport::reporterId).distinct().forEach(reporterId ->
			notificationService.notifySystem(reporterId, NotificationType.REPORT_RESULT, TargetType.REPORT,
				open.stream().filter(r -> r.reporterId().equals(reporterId)).findFirst().orElseThrow().id(), message));
		return new ResolveResponse(decision, targetStatus, reportStatus, closed, sanction);
	}

	private AdminReportDtos.Author author(Long userId) {
		return adminReportRepository.findAuthor(userId, sanctionRepository.countSanctions(userId));
	}
}
