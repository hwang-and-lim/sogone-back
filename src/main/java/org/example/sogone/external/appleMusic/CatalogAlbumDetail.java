package org.example.sogone.external.appleMusic;

import java.util.List;

public record CatalogAlbumDetail(
	CatalogAlbum album,
	List<CatalogArtist> artists,
	List<CatalogTrack> tracks
) {
}