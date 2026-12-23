package org.example.sogone.admin.sanction;

/** @param status APPLIED · PENDING_APPROVAL(영구 제한, 2차 승인 대기) */
public record SanctionResponse(Long sanctionId, String status) {
	public static final String APPLIED = "APPLIED";
	public static final String PENDING_APPROVAL = "PENDING_APPROVAL";
}
