package org.example.sogone.report.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.report.dto.ReportReason;
import org.example.sogone.report.dto.ReportRequest;
import org.example.sogone.report.dto.ReportResponse;
import org.example.sogone.report.dto.ReportTargetType;
import org.example.sogone.report.dto.TrackErrorReportRequest;
import org.example.sogone.report.repository.ReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/**
 * 신고: 같은 대상 중복 신고·자기 신고를 막고, 대기 중인 신고가 3건이 되면 대상을 자동으로 가린다
 * (사용자 신고는 운영자가 직접 판단 → 자동 블라인드 없음)
 */
@Service
@RequiredArgsConstructor
public class ReportService {
	static final int AUTO_BLIND_THRESHOLD = 3;

	private final ReportRepository reportRepository;
	private final CatalogEnsureService catalogEnsureService;
	private final TransactionTemplate transactionTemplate;

	@Transactional
	public ReportResponse report(Long reporterId, ReportRequest request) {
		String detail = blankToNull(request.detail());
		if (request.reason() == ReportReason.ETC && detail == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		ReportTargetType type = request.targetType();
		Long owner = reportRepository.findTargetOwner(type, request.targetId())
			.orElseThrow(() -> new BusinessException(notFound(type)));
		if (owner.equals(reporterId)) {
			throw new BusinessException(ErrorCode.CANNOT_REPORT_SELF);
		}

		reportRepository.lockTarget(type, request.targetId());
		Long reportId = reportRepository.insert(reporterId, type, request.targetId(), request.reason().name(), detail)
			.orElseThrow(() -> new BusinessException(ErrorCode.ALREADY_REPORTED));
		if (type != ReportTargetType.USER
			&& reportRepository.countPending(type, request.targetId()) >= AUTO_BLIND_THRESHOLD) {
			reportRepository.blind(type, request.targetId());
		}
		return new ReportResponse(reportId);
	}

	/** 곡 정보 오류 신고. DB에 없는 곡은 먼저 저장하고, 같은 곡은 24시간에 한 번 */
	public ReportResponse reportTrackError(Long userId, String appleId, TrackErrorReportRequest request) {
		if (request.errorType().needsService() && request.service() == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		// 곡 정보 자체 오류(제목·앨범)는 서비스와 무관하므로 보내도 저장하지 않는다
		String service = request.errorType().needsService() ? request.service().name() : null;
		Long trackId = catalogEnsureService.ensureTrack(appleId);
		Long reportId = transactionTemplate.execute(status -> {
			reportRepository.lockTrackError(userId, trackId);
			if (reportRepository.hasRecentTrackError(userId, trackId)) {
				throw new BusinessException(ErrorCode.ALREADY_REPORTED);
			}
			return reportRepository.insertTrackError(userId, trackId, request.errorType().name(),
				service, blankToNull(request.memo()));
		});
		return new ReportResponse(reportId);
	}

	private static ErrorCode notFound(ReportTargetType type) {
		return switch (type) {
			case POST -> ErrorCode.POST_NOT_FOUND;
			case COMMENT -> ErrorCode.COMMENT_NOT_FOUND;
			case TRACK_REVIEW, ALBUM_REVIEW -> ErrorCode.REVIEW_NOT_FOUND;
			case USER -> ErrorCode.USER_NOT_FOUND;
			case COLLECTION -> ErrorCode.COLLECTION_NOT_FOUND;
		};
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
