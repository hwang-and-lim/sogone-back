package org.example.sogone.collection.dto;

import java.time.Instant;
import java.util.List;

import org.example.sogone.user.dto.UserSummary;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 컬렉션 카드 (API 문서 10-1).
 *
 * @param coverArtworkUrls 앞 4곡의 앨범아트 (2×2 표지용)
 * @param containsTrack    내 컬렉션 목록에서 containsTrack을 줬을 때만 (그 곡이 담겼는지)
 */
public record CollectionCard(
	Long collectionId,
	String title,
	String description,
	boolean isPublic,
	int itemCount,
	int likeCount,
	List<String> coverArtworkUrls,
	UserSummary user,
	Instant updatedAt,
	@JsonInclude(JsonInclude.Include.NON_NULL)
	Boolean containsTrack
) {
}
