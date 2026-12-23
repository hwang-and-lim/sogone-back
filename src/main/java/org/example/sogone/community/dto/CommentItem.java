package org.example.sogone.community.dto;

import java.time.Instant;
import java.util.List;

import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.user.dto.UserSummary;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 댓글 하나 (API 문서 12-6).
 *
 * @param user    삭제된 댓글이면 null
 * @param deleted 삭제됐지만 대댓글이 있어 자리만 남긴 댓글
 * @param replies 최상위 댓글의 대댓글 (1단계만). 대댓글 자신에게는 없음(null → 응답에서 빠짐)
 */
public record CommentItem(
	Long commentId,
	UserSummary user,
	String body,
	List<TrackCard.Track> tracks,
	int likeCount,
	boolean likedByMe,
	boolean isMine,
	boolean deleted,
	Instant createdAt,
	@JsonInclude(JsonInclude.Include.NON_NULL)
	List<CommentItem> replies
) {
	public static final String DELETED_BODY = "삭제된 댓글이에요";
	public static final String BLINDED_BODY = "신고가 접수되어 가려진 댓글이에요";
}
