package org.example.sogone.external.appleMusic;

import java.time.LocalDate;
import java.util.List;

/**
 * 호출한 Apple Music API의 Client가 돌려줄 로컬 쪽 곡 모델
 *
 * @param appleId
 * @param isrc
 * @param title
 * @param artistName
 * @param albumName
 * @param durationMs
 * @param releaseDate
 * @param composer
 * @param contentRating
 * @param discNumber
 * @param trackNumber
 * @param genreNames
 * @param appleMusicUrl
 * @param previewUrl
 * @param artworkUrl
 * @param artworkBgColor
 * @param available
 * @param album
 * @param artists
 */
public record CatalogTrack(
	String appleId,
	String isrc,
	String title,
	String artistName,
	String albumName,
	Long durationMs,
	LocalDate releaseDate,
	String composer,
	String contentRating,
	Integer discNumber,
	Integer trackNumber,
	List<String> genreNames,
	String appleMusicUrl,
	String previewUrl,
	String artworkUrl,
	String artworkBgColor,
	boolean available,
	CatalogAlbum album,
	List<CatalogArtist> artists
) {
	
}
