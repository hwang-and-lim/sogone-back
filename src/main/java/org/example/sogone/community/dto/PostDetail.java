package org.example.sogone.community.dto;

import java.time.Instant;
import java.util.List;

import org.example.sogone.music.dto.GenreSummary;
import org.example.sogone.tag.dto.TagSummary;

/**
 * 글 상세 (API 문서 12-3). 글 카드에서 bodyPreview 대신 body 전체와 아래 필드가 더 있다.
 *
 * @param status NORMAL, 또는 작성자 본인이 보는 BLINDED
 */
public record PostDetail(
	Long postId,
	PostType type,
	GenreSummary genre,
	String title,
	String body,
	PostAuthor user,
	List<PostAttachment> attachments,
	List<TagSummary> tags,
	int likeCount,
	int commentCount,
	int wishlistCount,
	boolean likedByMe,
	CommentItem bestComment,
	boolean genreAuto,
	boolean isMine,
	String status,
	Instant createdAt,
	Instant updatedAt
) {
}
