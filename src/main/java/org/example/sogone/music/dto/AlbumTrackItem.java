package org.example.sogone.music.dto;

import org.example.sogone.music.entity.Track;

public record AlbumTrackItem(
	Long id,
	String appleId,
	String title,
	String artistDisplayName,
	Integer discNumber,
	Integer trackNumber,
	Integer durationMs,
	String previewUrl,
	// 이 곡의 별점 (평가가 없으면 average null, count 0)
	RatingSummary rating,
	// 내 별점 1~10 (평가하지 않았거나 비로그인이면 null)
	Integer myScore
) {
	public static AlbumTrackItem from(Track track, RatingSummary rating, Integer myScore) {
		return new AlbumTrackItem(
			track.getId(),
			track.getAppleId(),
			track.getTitle(),
			track.getArtistDisplayName(),
			track.getDiscNumber(),
			track.getTrackNumber(),
			track.getDurationMs(),
			track.isAvailable() ? track.getPreviewUrl() : null,
			rating,
			myScore
		);
	}
}
