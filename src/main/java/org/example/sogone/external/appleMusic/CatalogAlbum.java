package org.example.sogone.external.appleMusic;

import java.time.LocalDate;
import java.util.List;

public record CatalogAlbum(
	String appleId,
	String title,
	String artistName,
	LocalDate releaseDate,
	String recordLabel,
	String copyright,
	String upc,
	Integer trackCount,
	boolean single,
	List<String> genreNames,
	String appleMusicUrl,
	String artworkUrl,
	String artworkBgColor
) {
}