package org.example.sogone.community.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 댓글 쓰기 요청 (API 문서 12-7).
 *
 * @param parentId      대댓글이면 최상위 댓글 id
 * @param trackAppleIds 함께 소개할 곡, 최대 3곡
 */
public record CommentCreateRequest(
	@NotBlank(message = "댓글을 입력해 주세요") @Size(max = 1000, message = "댓글은 1,000자까지 쓸 수 있어요")
	String body,
	Long parentId,
	@Size(max = 3, message = "곡은 3개까지 붙일 수 있어요")
	List<String> trackAppleIds
) {
}
