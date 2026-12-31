package org.example.sogone.rating.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.example.sogone.tag.dto.TagSummary;
import org.example.sogone.user.dto.UserSummary;

/**
 * 사용자 평가 목록 항목 = "평가 항목"(6-5) + 곡 또는 앨범 요약.
 * 남의 목록에서는 나만 보기·가려진 리뷰의 글·태그만 비우고 별점은 보여 준다 (4-3)
 */
public record UserRatingItem(
	Long ratingId,
	UserSummary user,
	int score,
	String review,
	List<TagSummary> tags,   // 이 곡에 단 태그. 앨범이거나 볼 수 없는 리뷰면 빈 목록
	boolean isPublic,
	int likeCount,
	boolean likedByMe,
	Instant updatedAt,
	TrackSummary track,   // type=TRACK일 때
	AlbumSummary album    // type=ALBUM일 때
) {
	public record TrackSummary(String appleId, String title, String artistName, String albumTitle, String artworkUrl,
	                           String previewUrl) {
	}

	public record AlbumSummary(String appleId, String title, String artistName, LocalDate releaseDate,
	                           String artworkUrl) {
	}
}
