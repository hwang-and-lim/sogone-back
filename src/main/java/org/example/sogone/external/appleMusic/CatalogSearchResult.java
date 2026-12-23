package org.example.sogone.external.appleMusic;

import java.util.List;

public record CatalogSearchResult(
	List<CatalogArtist> artists,
	List<CatalogTrack> tracks,
	List<CatalogAlbum> albums

) {
	public static CatalogSearchResult empty() {
		return new CatalogSearchResult(List.of(), List.of(), List.of());
	}
}
