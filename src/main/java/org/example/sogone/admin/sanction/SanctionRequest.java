package org.example.sogone.admin.sanction;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * @param durationDays RESTRICTED면 필수 (1·7·30)
 * @param reason       사용자에게 보여 주는 문구
 * @param internalMemo 운영자끼리만
 * @param reportId     관련 신고 (선택)
 */
public record SanctionRequest(
	@NotNull SanctionAction action,
	Integer durationDays,
	@NotBlank @Size(max = 300) String reason,
	@Size(max = 500) String internalMemo,
	Long reportId
) {
}
