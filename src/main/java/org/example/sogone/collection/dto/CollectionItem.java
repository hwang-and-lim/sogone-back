package org.example.sogone.collection.dto;

import java.time.Instant;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;

/** 컬렉션에 담긴 곡 하나 */
public record CollectionItem(
	int position,
	TrackCard.Track track,
	RatingSummary rating,
	Integer myScore,
	Instant addedAt
) {
}
