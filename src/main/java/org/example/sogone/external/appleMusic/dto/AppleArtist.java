package org.example.sogone.external.appleMusic.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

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
	Relationships relationships,
	Views views                    // views=top-songs,full-albums,similar-artists 일 때만 채워짐
) {
	/**
	 * 아티스트 "뷰" (Apple이 미리 정리해 둔 목록). 형태는 관계(relationships)와 같다: { data: [...], next }
	 * - top-songs: 인기곡
	 * - full-albums: 정규 앨범 (한 페이지씩, 다음 페이지는 next)
	 * - similar-artists: 비슷한 아티스트
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Views(
		@JsonProperty("top-songs") AppleRelationship<AppleTrack> topSongs,
		@JsonProperty("full-albums") AppleRelationship<AppleAlbum> fullAlbums,
		@JsonProperty("similar-artists") AppleRelationship<AppleArtist> similarArtists
	) {
	}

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
