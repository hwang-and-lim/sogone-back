package org.example.sogone.collection.repository;

/**
 * 권한·노출 판단에 쓰는 컬렉션 상태.
 * status: NORMAL · BLINDED(신고 3건, 주인만 봄) · REMOVED(운영자 삭제, 아무도 못 봄)
 */
public record CollectionState(Long userId, boolean isPublic, boolean deleted, int itemCount, String status) {

	public boolean isOwnedBy(Long viewerId) {
		return userId.equals(viewerId);
	}

	public boolean isVisibleTo(Long viewerId) {
		if (deleted || "REMOVED".equals(status)) {
			return false;
		}
		return isOwnedBy(viewerId) || (isPublic && "NORMAL".equals(status));
	}
}
