package org.example.sogone.admin.dashboard;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import org.example.sogone.admin.dashboard.DashboardDtos.AppleApiDaily;
import org.example.sogone.admin.dashboard.DashboardDtos.Dashboard;
import org.example.sogone.admin.dashboard.DashboardDtos.QueueItem;
import org.example.sogone.admin.dashboard.DashboardRepository.QueueRow;
import org.example.sogone.admin.tag.AdminTagRepository;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** 운영자 대시보드·Apple API 통계 (API 문서 16-1, 16-10) */
@Service
@RequiredArgsConstructor
public class DashboardService {
	static final int QUEUE_SIZE = 20;
	static final Duration REPORT_TARGET = Duration.ofHours(24);
	static final Duration TRACK_ERROR_TARGET = Duration.ofHours(72);
	/** Apple 통계는 한국 날짜로 쌓인다 (AppleApiStatsRecorder) */
	private static final Clock KST = Clock.system(ZoneId.of("Asia/Seoul"));
	private static final long MAX_RANGE_DAYS = 92;
	private static final Map<String, String> TARGET_LABELS = Map.of("POST", "글", "COMMENT", "댓글", "TRACK_REVIEW",
		"곡 리뷰", "ALBUM_REVIEW", "앨범 리뷰", "COLLECTION", "컬렉션", "USER", "사용자");

	private final DashboardRepository dashboardRepository;
	private final AdminTagRepository adminTagRepository;

	@Transactional(readOnly = true)
	public Dashboard dashboard() {
		Instant now = Instant.now();
		List<QueueItem> queue = dashboardRepository.findQueue(QUEUE_SIZE).stream().map(row -> queueItem(row, now))
			.toList();
		return new Dashboard(dashboardRepository.counts(adminTagRepository.countCandidates()), queue,
			dashboardRepository.appleApi(LocalDate.now(KST)));
	}

	/** 기본은 오늘까지 7일. 최대 92일 */
	@Transactional(readOnly = true)
	public List<AppleApiDaily> appleApi(LocalDate from, LocalDate to) {
		LocalDate end = to == null ? LocalDate.now(KST) : to;
		LocalDate start = from == null ? end.minusDays(6) : from;
		if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) >= MAX_RANGE_DAYS) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return dashboardRepository.appleApiDaily(start, end);
	}

	private static QueueItem queueItem(QueueRow row, Instant now) {
		boolean report = "REPORT".equals(row.kind());
		Duration waited = Duration.between(row.waitingSince(), now);
		if (report) {
			String summary = TARGET_LABELS.getOrDefault(row.targetType(), row.targetType()) + " · 신고 " + row.count()
				+ "건 · " + row.topReason();
			return new QueueItem("REPORT", row.targetType(), row.targetId(), null, summary, row.waitingSince(),
				waited.compareTo(REPORT_TARGET) > 0);
		}
		return new QueueItem("TRACK_ERROR", null, null, row.targetId(),
			row.label() + " · " + row.topReason() + " " + row.count() + "건", row.waitingSince(),
			waited.compareTo(TRACK_ERROR_TARGET) > 0);
	}
}
