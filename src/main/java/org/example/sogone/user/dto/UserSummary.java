package org.example.sogone.user.dto;

/** 목록에 쓰는 사용자 요약 */
public record UserSummary(
	Long userId,
	String nickname,
	String profileImageUrl
) {
}
