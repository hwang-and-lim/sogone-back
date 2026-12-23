package org.example.sogone.collection.dto;

import jakarta.validation.constraints.Size;

/** 컬렉션 수정. 보낸(null이 아닌) 필드만 바꾼다 */
public record CollectionUpdateRequest(
	@Size(max = 100, message = "제목은 100자까지 쓸 수 있어요")
	String title,
	@Size(max = 500, message = "설명은 500자까지 쓸 수 있어요")
	String description,
	Boolean isPublic
) {
}
