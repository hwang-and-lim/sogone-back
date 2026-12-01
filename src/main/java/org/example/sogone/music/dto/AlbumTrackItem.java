package org.example.sogone.music.dto;

import org.example.sogone.music.entity.Track;

public record AlbumTrackItem(
	Long id,
	String appleId,
	String title,
	String artistDisplayName,
	Integer discNumber,
	Integer trackNumber,
	Integer durationMs,
	String previewUrl
) {
	public static AlbumTrackItem from(Track track) {
		return new AlbumTrackItem(
			track.getId(),
			track.getAppleId(),
			track.getTitle(),
			track.getArtistDisplayName(),
			track.getDiscNumber(),
			track.getTrackNumber(),
			track.getDurationMs(),
			track.getPreviewUrl()
		);
	}
}
