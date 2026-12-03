package org.example.sogone.community.repository;

import org.example.sogone.community.dto.PostType;

/** 권한·노출 판단에 쓰는 글 상태 */
public record PostState(Long userId, PostType type, String status, boolean genreAuto, boolean deleted) {

	public boolean isOwnedBy(Long viewerId) {
		return userId.equals(viewerId);
	}

	/** 보는 사람에게 보이는 글인지: 정상 글, 또는 작성자 본인이 보는 블라인드 글 */
	public boolean isVisibleTo(Long viewerId) {
		if (deleted) {
			return false;
		}
		return "NORMAL".equals(status) || ("BLINDED".equals(status) && isOwnedBy(viewerId));
	}
}
