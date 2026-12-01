package org.example.sogone.external.appleMusic.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AppleArtistResponse(
	List<AppleArtist> data
) {
	public AppleArtist first() {
		return (data == null || data.isEmpty()) ? null : data.get(0);
	}
}
