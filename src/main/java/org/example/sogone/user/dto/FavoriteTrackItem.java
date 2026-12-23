package org.example.sogone.user.dto;

import org.example.sogone.music.dto.TrackCard;

/** 인생곡 한 칸 (position 1~10, 곡 요약) */
public record FavoriteTrackItem(
	int position,
	TrackCard.Track track
) {
}
