package org.example.sogone.music.dto;

import java.time.LocalDate;

/**
 * 아티스트 상세·디스코그래피의 앨범 한 줄.
 *
 * @param rating DB에 저장된 앨범이면 별점, 아니면 null
 */
public record ArtistAlbumItem(
	String appleId,
	String title,
	LocalDate releaseDate,
	boolean isSingle,
	String artworkUrl,
	RatingSummary rating
) {
}
