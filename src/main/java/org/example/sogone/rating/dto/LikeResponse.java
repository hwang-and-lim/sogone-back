package org.example.sogone.rating.dto;

/** 좋아요·취소 결과 */
public record LikeResponse(int likeCount, boolean liked) {
}
