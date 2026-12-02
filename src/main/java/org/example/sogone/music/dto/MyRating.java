package org.example.sogone.music.dto;

/**
 * 내 평가. 평가하지 않았거나 비로그인이면 응답에서 null.
 *
 * @param score 별점 1~10
 */
public record MyRating(
	Long id,
	int score,
	String review,
	boolean isPublic
) {
}
