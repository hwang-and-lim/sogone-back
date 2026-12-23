package org.example.sogone.music.dto;

import org.example.sogone.music.entity.Artist;
import org.example.sogone.music.entity.TrackArtist;

public record ArtistSummary(
	Long id,
	String name
) {
	public static ArtistSummary from(Artist artist) {
		return new ArtistSummary(artist.getId(), artist.getName());
	}

	public static ArtistSummary from(TrackArtist ta) {
		return new ArtistSummary(ta.getArtist().getId(), ta.getArtist().getName());
	}
}
