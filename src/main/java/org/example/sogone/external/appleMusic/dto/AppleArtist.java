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
	Attributes attributes,
	Relationships relationships
) {
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Attributes(
		String name,
		List<String> genreNames,
		String url,
		AppleArtwork artwork
	) {
	}

	/**
	 * include=albums 로 함께 오는 관계.
	 * Apple 아티스트에는 곡(tracks) 관계가 없다 (인기곡은 views=top-songs 별도 기능)
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Relationships(
		AppleRelationship<AppleAlbum> albums
	) {
	}
}
