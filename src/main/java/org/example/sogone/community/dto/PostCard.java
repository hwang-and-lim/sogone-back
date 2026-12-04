package org.example.sogone.community.dto;

import java.time.Instant;
import java.util.List;

import org.example.sogone.music.dto.GenreSummary;
import org.example.sogone.tag.dto.TagSummary;

/**
 * 글 카드 (API 문서 12-1). 목록·사용자 글 목록에서 쓴다.
 *
 * @param bodyPreview 본문 앞 120자
 * @param bestComment REQUEST 글의 베스트 답변 (댓글 기능에서 채운다)
 */
public record PostCard(
	Long postId,
	PostType type,
	GenreSummary genre,
	String title,
	String bodyPreview,
	PostAuthor user,
	List<PostAttachment> attachments,
	List<TagSummary> tags,
	int likeCount,
	int commentCount,
	int wishlistCount,
	boolean likedByMe,
	CommentItem bestComment,
	Instant createdAt
) {
}
