package org.example.sogone.collection.repository;

/** 권한·노출 판단에 쓰는 컬렉션 상태 */
public record CollectionState(Long userId, boolean isPublic, boolean deleted, int itemCount) {

	public boolean isOwnedBy(Long viewerId) {
		return userId.equals(viewerId);
	}

	/** 삭제되지 않았고, 공개이거나 내 것 */
	public boolean isVisibleTo(Long viewerId) {
		return !deleted && (isPublic || isOwnedBy(viewerId));
	}
}
