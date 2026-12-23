package org.example.sogone.music.dto;

/**
 * 목록용 곡 카드 (아티스트 인기곡 등).
 *
 * @param rating  DB에 저장된 곡이면 별점, 저장되지 않은 곡이면 null
 * @param myScore 내 별점 1~10 (평가하지 않았거나 비로그인이면 null)
 */
public record TrackCard(
	Track track,
	RatingSummary rating,
	Integer myScore
) {
	/** 곡 요약 */
	public record Track(
		String appleId,
		String title,
		String artistName,
		String albumTitle,
		String artworkUrl,   // "{w}x{h}" 템플릿
		String previewUrl
	) {
	}
}
