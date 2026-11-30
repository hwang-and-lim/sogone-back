package org.example.sogone.external.appleMusic.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 검색 응답
 *
 * @param results
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AppleSearchResponse(
	Results results
) {
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Results(
		@JsonProperty("songs")
		AppleRelationship<AppleTrack> tracks,
		AppleRelationship<AppleAlbum> albums,
		AppleRelationship<AppleArtist> artists
	) {
	}

	public AppleRelationship<AppleTrack> tracksOrNull() {
		return results == null ? null : results.tracks;
	}
}
