package org.example.sogone.wishlist.dto;

public enum WishlistFilter {
	ALL,       // 전부
	UNRATED,   // 아직 평가 안 한 곡 (rated_at IS NULL)
	RATED      // 평가한 곡
}
