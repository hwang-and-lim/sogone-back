package org.example.sogone.admin.dashboard;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

public final class DashboardDtos {
	private DashboardDtos() {
	}

	public record Counts(long pendingReportTargets, long tagPromotionCandidates, long pendingTrackErrors,
						 long restrictedUsers, long pendingPermanentApprovals) {
	}

	/**
	 * @param kind    REPORT(targetType·targetId) · TRACK_ERROR(trackId)
	 * @param overdue 처리 목표(신고 24시간, 곡 정보 오류 72시간)를 넘겼으면 true
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record QueueItem(String kind, String targetType, Long targetId, Long trackId, String summary,
							Instant waitingSince, boolean overdue) {
	}

	/** @param cacheHitRate 캐시 적중 / (Apple 호출 + 캐시 적중) */
	public record AppleApiToday(long callCount, double cacheHitRate, long error429Count, long circuitOpenCount) {
	}

	public record Dashboard(Counts counts, List<QueueItem> queue, AppleApiToday appleApiToday) {
	}

	public record AppleApiDaily(LocalDate date, String purpose, int callCount, int cacheHitCount, int error429Count,
								int errorOtherCount, int circuitOpenCount, int avgLatencyMs) {
	}
}
