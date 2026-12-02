package org.example.sogone.user.dto;

/**
 * 프로필 수정 (PATCH: 보낸 필드만 바꾼다, null이면 그대로).
 * - nickname: 2~20자, 한글·영문·숫자·_
 * - bio: 최대 150자, ""면 비움
 * - profileImageUrl: ""면 비움 (이미지 업로드 API는 보류)
 */
public record ProfileUpdateRequest(
	String nickname,
	String bio,
	String profileImageUrl
) {
}
