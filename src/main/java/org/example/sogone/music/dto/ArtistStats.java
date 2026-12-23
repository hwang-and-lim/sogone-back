package org.example.sogone.music.dto;

/**
 * 아티스트 통계 (artist_stats).
 *
 * @param followerCount 팔로워 수
 * @param rating        이 아티스트 곡들의 평가 합계로 낸 평균·개수
 */
public record ArtistStats(
	int followerCount,
	RatingSummary rating
) {
	public static ArtistStats empty() {
		return new ArtistStats(0, RatingSummary.empty());
	}
}
