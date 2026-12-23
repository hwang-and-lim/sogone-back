package org.example.sogone.wishlist.dto;

/**
 * 들어볼래요 담기 (본문은 선택).
 *
 * @param postId 커뮤니티 글에서 담았으면 그 글 (posts.wishlist_count를 올린다)
 */
public record WishlistAddRequest(
	WishlistSource source,
	Long postId
) {
}
