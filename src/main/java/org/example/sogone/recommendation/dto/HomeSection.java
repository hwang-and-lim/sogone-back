package org.example.sogone.recommendation.dto;

import java.util.List;

import org.example.sogone.community.dto.PostCard;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 홈 섹션 하나 (새로고침 API도 같은 모양).
 * baseTrack은 SIMILAR_TO, genre는 GENRE, posts는 COMMUNITY에만 있다
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record HomeSection(
	RecSection section,
	String title,
	BaseTrack baseTrack,
	GenreRef genre,
	List<RecItem> items,
	List<PostCard> posts
) {
	public record BaseTrack(String appleId, String title) {
	}

	public record GenreRef(Long id, String slug) {
	}

	public static HomeSection tracks(RecSection section, String title, List<RecItem> items) {
		return new HomeSection(section, title, null, null, items, null);
	}
}
