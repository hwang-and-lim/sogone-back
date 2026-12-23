package org.example.sogone.music.dto;

import org.example.sogone.music.entity.Genre;

/** 장르 요약 (id·이름·slug) */
public record GenreSummary(
	Long id,
	String name,
	String slug
) {
	public static GenreSummary from(Genre genre) {
		return new GenreSummary(genre.getId(), genre.getName(), genre.getSlug());
	}
}
