package org.example.sogone.user.dto;

/** 팔로워·팔로잉 목록 항목. isFollowing = 보는 내가 이 사용자를 팔로우 중인지 */
public record FollowUserItem(
	Long userId,
	String nickname,
	String profileImageUrl,
	boolean isFollowing
) {
}
