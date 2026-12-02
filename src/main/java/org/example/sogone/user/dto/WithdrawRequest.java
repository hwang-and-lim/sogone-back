package org.example.sogone.user.dto;

/**
 * 탈퇴 요청.
 *
 * @param password LOCAL(이메일·비밀번호) 수단이 있으면 필수, 소셜만 있으면 생략
 * @param reason   선택. 저장할 테이블이 없어 지금은 로그로만 남긴다
 */
public record WithdrawRequest(
	String password,
	String reason
) {
}
