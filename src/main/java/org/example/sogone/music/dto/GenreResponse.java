package org.example.sogone.music.dto;

import org.example.sogone.music.entity.TrackGenre;

public record GenreResponse(
	Long id,
	String name,
	String slug,
	boolean primary
) {
	public static GenreResponse from(TrackGenre trackGenre) {
		var genre = trackGenre.getGenre();
		return new GenreResponse(
			genre.getId(),
			genre.getName(),
			genre.getSlug(),
			trackGenre.isPrimary()
		);
	}
}
