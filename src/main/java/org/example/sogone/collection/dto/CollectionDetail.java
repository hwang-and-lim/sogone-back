package org.example.sogone.collection.dto;

import java.time.Instant;
import java.util.List;

import org.example.sogone.user.dto.UserSummary;

/** 컬렉션 상세 (API 문서 10-3). 최대 200곡이라 항목을 한 번에 준다 */
public record CollectionDetail(
	Long collectionId,
	String title,
	String description,
	boolean isPublic,
	int itemCount,
	UserSummary user,
	boolean isMine,
	List<CollectionItem> items,
	Instant createdAt,
	Instant updatedAt
) {
}
