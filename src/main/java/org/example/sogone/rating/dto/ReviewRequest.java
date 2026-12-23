package org.example.sogone.rating.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 리뷰 쓰기·고치기 요청. review는 앞뒤 공백을 지운 뒤 1~1,000자 (서비스에서 확인)
 *
 * @param isPublic 선택, 기본 true. false면 "나만 보기"
 */
public record ReviewRequest(
	@NotBlank(message = "리뷰를 입력해 주세요")
	String review,
	Boolean isPublic
) {
}
