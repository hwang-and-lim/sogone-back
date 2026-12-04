package org.example.sogone.collection.repository;

/** 권한·노출 판단에 쓰는 컬렉션 상태 */
public record CollectionState(Long userId, boolean isPublic, boolean deleted, int itemCount, boolean blinded) {

	public boolean isOwnedBy(Long viewerId) {
		return userId.equals(viewerId);
	}

	/** 삭제되지 않았고, 내 것이거나 공개이면서 블라인드되지 않은 것 */
	public boolean isVisibleTo(Long viewerId) {
		return !deleted && (isOwnedBy(viewerId) || (isPublic && !blinded));
	}
}
