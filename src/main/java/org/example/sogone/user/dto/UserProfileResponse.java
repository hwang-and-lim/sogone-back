package org.example.sogone.user.dto;

/** 사용자 프로필 (API 문서 4-1) */
public record UserProfileResponse(
	Long userId,
	String nickname,
	String bio,
	String profileImageUrl,
	Stats stats,
	boolean isFollowing,   // 내가 이 사용자를 팔로우 중 (비로그인이면 false)
	boolean isBlocked,     // 내가 이 사용자를 차단함 (비로그인이면 false)
	boolean isMe
) {
	/**
	 * @param hitRate 추천 적중률: 내가 커뮤니티에 추천한 곡에 다른 사람들이 준 평균 별점 (화면값). 5개 미만이면 null
	 */
	public record Stats(int ratingCount, int reviewCount, int followerCount, int followingCount,
	                    int recommendedTrackCount, Double hitRate) {
	}
}
