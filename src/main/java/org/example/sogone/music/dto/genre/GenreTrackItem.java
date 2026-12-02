package org.example.sogone.music.dto.genre;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;

/** 장르의 곡 한 줄: 곡 요약 + 별점 */
public record GenreTrackItem(
	TrackCard.Track track,
	RatingSummary rating
) {
}
