package org.example.sogone.wishlist.dto;

import java.time.Instant;

import org.example.sogone.music.dto.TrackCard;

/**
 * 들어볼래요 항목.
 *
 * @param myScore 평가했으면 내 별점, 아니면 null
 */
public record WishlistItem(
	TrackCard.Track track,
	String source,
	Instant addedAt,
	Integer myScore
) {
}
