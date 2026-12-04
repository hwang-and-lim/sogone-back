package org.example.sogone.community.repository;

/** 권한·노출 판단에 쓰는 댓글 상태 */
public record CommentState(Long postId, Long userId, Long parentId, String status, boolean deleted) {

	/** 좋아요·답글을 달 수 있는 정상 댓글인지 */
	public boolean isActive() {
		return !deleted && "NORMAL".equals(status);
	}
}
