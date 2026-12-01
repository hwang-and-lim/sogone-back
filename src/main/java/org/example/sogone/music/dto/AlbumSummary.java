package org.example.sogone.music.dto;

import java.time.LocalDate;

import org.example.sogone.music.entity.Album;

public record AlbumSummary(
	Long id,
	String appleId,
	String title,
	String artistDisplayName,
	LocalDate releaseDate,
	String artworkUrl,
	String artworkBgColor
) {
	static AlbumSummary from(Album album) {
		return new AlbumSummary(
			album.getId(),
			album.getAppleId(),
			album.getTitle(),
			album.getArtistDisplayName(),
			album.getReleaseDate(),
			album.getArtworkUrl(),
			album.getArtworkBgColor()
		);
	}
}
