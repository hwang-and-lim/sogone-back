package org.example.sogone.external.appleMusic.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 앨범 리소스, 앨범명, 레이블, 저작권, UPC, 수록곡 수, 싱글 여부, 앨범 아트
 *
 * @param id
 * @param type
 * @param attributes
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AppleAlbum(
	String id,
	String type,
	Attributes attributes,
	Relationships relationships
) {
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Attributes(
		String name,
		String artistName,
		String releaseDate,
		String recordLabel,
		String copyright,
		String upc,
		Integer trackCount,
		Boolean isSingle,
		List<String> genreNames,
		String url,
		AppleArtwork artwork
	) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Relationships(
		AppleRelationship<AppleTrack> tracks,
		AppleRelationship<AppleArtist> artists
	) {
	}
}
