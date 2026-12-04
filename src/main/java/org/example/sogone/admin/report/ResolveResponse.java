package org.example.sogone.admin.report;

import org.example.sogone.admin.sanction.SanctionResponse;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * @param reportStatus   닫은 신고들의 상태 (DISMISSED · ACTIONED)
 * @param handledReports 이번에 닫은 신고 수
 * @param sanction       REMOVE_AND_SANCTION일 때만
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ResolveResponse(ReportDecision decision, String targetStatus, String reportStatus, int handledReports,
							  SanctionResponse sanction) {
}
