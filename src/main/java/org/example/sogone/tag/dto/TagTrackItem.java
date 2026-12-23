package org.example.sogone.tag.dto;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;

/**
 * 태그의 곡 한 줄.
 *
 * @param tagCount 이 곡에 이 태그(묶인 태그 포함)를 단 사람 수
 */
public record TagTrackItem(
	TrackCard.Track track,
	RatingSummary rating,
	int tagCount
) {
}
