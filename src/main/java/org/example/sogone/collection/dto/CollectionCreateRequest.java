package org.example.sogone.collection.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 컬렉션 만들기 (API 문서 10-2).
 *
 * @param isPublic          선택, 기본 true
 * @param firstTrackAppleId 선택. 만들면서 이 곡을 담는다
 */
public record CollectionCreateRequest(
	@NotBlank(message = "제목을 입력해 주세요") @Size(max = 100, message = "제목은 100자까지 쓸 수 있어요")
	String title,
	@Size(max = 500, message = "설명은 500자까지 쓸 수 있어요")
	String description,
	Boolean isPublic,
	String firstTrackAppleId
) {
}
