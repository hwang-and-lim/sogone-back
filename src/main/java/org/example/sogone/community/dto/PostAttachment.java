package org.example.sogone.community.dto;

import org.example.sogone.music.dto.TrackCard;

/**
 * 글에 첨부한 곡·앨범 (kind에 따라 track·album 중 하나만 채운다).
 *
 * @param authorScore 글을 쓸 때 작성자가 준 별점 (post_tracks.author_score)
 * @param myScore     곡의 내 별점 (앨범·비로그인이면 null)
 * @param inWishlist  곡을 내가 들어볼래요에 담았는지 (앨범이면 null)
 */
public record PostAttachment(
	int position,
	String kind,
	TrackCard.Track track,
	Album album,
	Integer authorScore,
	Integer myScore,
	Boolean inWishlist
) {
	/** 앨범 요약 */
	public record Album(String appleId, String title, String artistName, String artworkUrl) {
	}
}
