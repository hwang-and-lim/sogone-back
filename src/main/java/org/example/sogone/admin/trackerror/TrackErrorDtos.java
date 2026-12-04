package org.example.sogone.admin.trackerror;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class TrackErrorDtos {
	private TrackErrorDtos() {
	}

	public record TrackRef(Long id, String appleId, String title, String artistName) {
	}

	/**
	 * @param errorTypes 오류 유형별 신고 수
	 * @param services   음악 서비스별 신고 수 (서비스를 고르지 않은 신고는 빠짐)
	 * @param memos      신고자가 남긴 메모 (최근 10개)
	 */
	public record TrackErrorGroup(TrackRef track, int reportCount, Map<String, Integer> errorTypes,
								  Map<String, Integer> services, List<String> memos, Instant firstReportedAt) {
	}

	/** @param resync true면 곡 정보를 Apple에서 다시 받아 온다 (없으면 false) */
	public record ResolveRequest(@NotNull @Pattern(regexp = "FIXED|REJECTED") String status,
								 @Size(max = 500) String memo, Boolean resync) {
		public boolean resyncRequested() {
			return Boolean.TRUE.equals(resync);
		}
	}

	/** @param resynced resync를 요청했고 Apple에서 다시 받아 오는 데 성공했으면 true */
	public record ResolveResponse(Long trackId, String status, int handledReports, boolean resynced) {
	}
}
