package org.example.sogone.admin.report;

import org.example.sogone.admin.sanction.SanctionRequest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param sanction REMOVE_AND_SANCTION이면 필수 (16-5와 같은 규칙) */
public record ResolveRequest(
	@NotNull ReportDecision decision,
	@Valid SanctionRequest sanction,
	@Size(max = 500) String memo
) {
}
