package org.example.sogone.external.appleMusic.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 곡 리소스
 * attributes에 제목, 아티스트명, 재생 시간, 발매일, ISRC, 미리듣기, 앨범아트, playParams
 * relationships에 include로 받은 앨범, 아티스트가 있음
 *
 * @param id
 * @param type
 * @param attributes
 * @param relationships
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AppleTrack(
	String id,
	String type,
	Attributes attributes,
	Relationships relationships
) {
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Attributes(
		String name,
		String artistName,
		String albumName,
		Long durationInMillis,
		String releaseDate,
		String isrc,
		String composerName,
		String contentRating,
		Integer discNumber,
		Integer trackNumber,
		List<String> genreNames,
		String url,
		AppleArtwork artwork,
		List<Preview> previews,
		PlayParams playParams
	) {
		public String previewUrl() {
			return (previews == null || previews.isEmpty()) ? null : previews.get(0).url;
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Preview(
		String url
	) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record PlayParams(
		String id,
		String kind
	) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Relationships(
		AppleRelationship<AppleAlbum> albums,
		AppleRelationship<AppleArtist> artists
	) {
	}
}
