package org.example.sogone.rating.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 별점 남기기·바꾸기 요청.
 *
 * @param score  1~10 정수 (화면값 ÷2)
 * @param source 선택. 처음 평가할 때만 저장
 */
public record RatingRequest(
	@NotNull(message = "별점을 입력해 주세요")
	@Min(value = 1, message = "1 이상 10 이하로 입력해 주세요")
	@Max(value = 10, message = "1 이상 10 이하로 입력해 주세요")
	Integer score,
	RatingSource source
) {
}
