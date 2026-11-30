package org.example.sogone.external.appleMusic.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 아티스트 리소스
 * 이름, 장르, 링크
 * 피처링이 있으면 여러명
 *
 * @param id
 * @param type
 * @param attributes
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AppleArtist(
	String id,
	String type,
	Attributes attributes
) {
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Attributes(
		String name,
		List<String> genreNames,
		String url,
		AppleArtwork artwork
	) {
	}

}
