package org.example.sogone.music.dto;

import org.example.sogone.music.entity.Track;

public record ArtistTrackItem(
	Long id,
	String appleId,
	String title,
	Integer durationMs,
	String previewUrl
) {
	public static ArtistTrackItem from(Track track) {
		return new ArtistTrackItem(
			track.getId(),
			track.getAppleId(),
			track.getTitle(),
			track.getDurationMs(),
			track.getPreviewUrl()
		);
	}
}
