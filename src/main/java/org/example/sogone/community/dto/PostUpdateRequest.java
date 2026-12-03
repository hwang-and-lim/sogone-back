package org.example.sogone.community.dto;

import java.util.List;

import jakarta.validation.constraints.Size;

/**
 * 글 수정 요청 (API 문서 12-4). 보낸(null이 아닌) 필드만 바꾸고, attachments·tags는 통째로 교체한다.
 * type은 바꿀 수 없다
 */
public record PostUpdateRequest(
	@Size(max = 150, message = "제목은 150자까지 쓸 수 있어요")
	String title,
	@Size(max = 5000, message = "본문은 5,000자까지 쓸 수 있어요")
	String body,
	Long genreId,
	@Size(max = 10, message = "첨부는 10개까지 할 수 있어요")
	List<AttachmentRequest> attachments,
	List<String> tags
) {
}
