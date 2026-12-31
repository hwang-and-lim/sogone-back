package org.example.sogone.music.dto;

import org.example.sogone.music.entity.Artist;
import org.example.sogone.music.entity.TrackArtist;

public record ArtistSummary(
	Long id,
	String appleId,
	String name
) {
	public static ArtistSummary from(Artist artist) {
		return new ArtistSummary(artist.getId(), artist.getAppleId(), artist.getName());
	}

	public static ArtistSummary from(TrackArtist ta) {
		return from(ta.getArtist());
	}
}
