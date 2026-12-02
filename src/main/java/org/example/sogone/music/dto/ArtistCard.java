package org.example.sogone.music.dto;

/** 비슷한 아티스트 등 목록용 아티스트 카드 */
public record ArtistCard(
	String appleId,
	String name,
	String artworkUrl
) {
}
