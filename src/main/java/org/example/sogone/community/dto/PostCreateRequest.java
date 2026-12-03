package org.example.sogone.community.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 글쓰기 요청 (API 문서 12-2).
 * 첨부 개수(RECOMMEND는 1~10)·태그 이름 규칙은 서비스에서 확인한다
 */
public record PostCreateRequest(
	@NotNull(message = "글 유형을 골라 주세요")
	PostType type,
	@NotBlank(message = "제목을 입력해 주세요") @Size(max = 150, message = "제목은 150자까지 쓸 수 있어요")
	String title,
	@NotBlank(message = "본문을 입력해 주세요") @Size(max = 5000, message = "본문은 5,000자까지 쓸 수 있어요")
	String body,
	Long genreId,
	@Size(max = 10, message = "첨부는 10개까지 할 수 있어요")
	List<AttachmentRequest> attachments,
	List<String> tags
) {
}
