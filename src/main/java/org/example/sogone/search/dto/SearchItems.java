package org.example.sogone.search.dto;

import java.time.LocalDate;

import org.example.sogone.music.dto.RatingSummary;

/** 검색 결과 항목들 */
public final class SearchItems {
	private SearchItems() {
	}

	/** @param rating DB에 있는 곡이면 별점, Apple에서만 찾은 곡이면 null */
	public record TrackItem(
		String appleId,
		String title,
		String artistName,
		String albumTitle,
		String artworkUrl,
		String previewUrl,
		RatingSummary rating
	) {
		public TrackItem withRating(RatingSummary newRating) {
			return new TrackItem(appleId, title, artistName, albumTitle, artworkUrl, previewUrl, newRating);
		}
	}

	public record AlbumItem(
		String appleId,
		String title,
		String artistName,
		LocalDate releaseDate,
		String artworkUrl
	) {
	}

	public record ArtistItem(
		String appleId,
		String name,
		String artworkUrl
	) {
	}

	public record UserItem(
		Long userId,
		String nickname,
		String profileImageUrl
	) {
	}
}
