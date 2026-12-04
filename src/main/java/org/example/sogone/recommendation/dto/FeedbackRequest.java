package org.example.sogone.recommendation.dto;

import jakarta.validation.constraints.NotNull;

/** @param impressionId 선택. 있으면 그 노출의 반응을 DISMISS로 남긴다 */
public record FeedbackRequest(
	@NotNull FeedbackType type,
	Long impressionId
) {
}
