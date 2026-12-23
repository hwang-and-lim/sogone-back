package org.example.sogone.admin.report;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.example.sogone.admin.sanction.SanctionRepository.SanctionItem;

/** 운영자 신고 목록·상세 응답 */
public final class AdminReportDtos {
	private AdminReportDtos() {
	}

	/** @param sanctionCount 작성자의 누적 위반 수 (해제 기록 제외) */
	public record Author(Long userId, String nickname, String status, int sanctionCount) {
	}

	/** 같은 대상의 신고를 한 줄로 */
	public record ReportGroup(String targetType, Long targetId, String targetPreview, Author author, int reportCount,
							  Map<String, Integer> reasons, String status, Instant firstReportedAt) {
	}

	public record Reporter(Long userId, String nickname) {
	}

	public record ReportItem(Long reportId, Reporter reporter, String reason, String detail, String status,
							 Instant createdAt, Long handledBy, Instant handledAt) {
	}

	/** @param status 대상의 현재 상태 (NORMAL·BLINDED·REMOVED, 사용자는 ACTIVE·RESTRICTED 등) */
	public record Target(String content, String status, Instant createdAt) {
	}

	public record ReportDetail(String targetType, Long targetId, Target target, Author author,
							   List<ReportItem> reports, List<SanctionItem> sanctions) {
	}
}
