package org.example.sogone.taste.dto;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;

/** 비슷한 곡 한 줄 */
public record SimilarTrackItem(
	TrackCard.Track track,
	RatingSummary rating
) {
}
