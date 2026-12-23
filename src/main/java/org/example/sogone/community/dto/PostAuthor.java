package org.example.sogone.community.dto;

/**
 * 글 작성자.
 * @param hitRate 추천 적중률 (프로필과 같은 계산, 5개 미만이면 null)
 */
public record PostAuthor(Long userId, String nickname, String profileImageUrl, Double hitRate) {
}
