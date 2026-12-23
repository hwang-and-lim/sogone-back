package org.example.sogone.report.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param detail 선택, 최대 500자. reason이 ETC면 필수 */
public record ReportRequest(
	@NotNull ReportTargetType targetType,
	@NotNull Long targetId,
	@NotNull ReportReason reason,
	@Size(max = 500) String detail
) {
}
