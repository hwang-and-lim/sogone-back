package org.example.sogone.community.repository;

import java.sql.Types;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 댓글 쓰기·삭제·좋아요 (comments, comment_tracks, comment_likes, posts.comment_count) */
@Repository
@RequiredArgsConstructor
public class CommentRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public Long insert(Long postId, Long userId, Long parentId, String body) {
		return jdbc.queryForObject("""
				INSERT INTO comments (post_id, user_id, parent_id, body)
				VALUES (:postId, :userId, :parentId, :body) RETURNING id
				""",
			new MapSqlParameterSource().addValue("postId", postId).addValue("userId", userId)
				.addValue("parentId", parentId, Types.BIGINT).addValue("body", body),
			Long.class);
	}

	public void insertTrack(Long commentId, Long trackId, int position) {
		jdbc.update("""
				INSERT INTO comment_tracks (comment_id, track_id, position) VALUES (:commentId, :trackId, :position)
				ON CONFLICT DO NOTHING
				""", Map.of("commentId", commentId, "trackId", trackId, "position", position));
	}

	public Optional<CommentState> findState(Long commentId) {
		return jdbc.query("""
				SELECT post_id, user_id, parent_id, status, deleted_at IS NOT NULL AS deleted
				FROM comments WHERE id = :id
				""", Map.of("id", commentId),
			(rs, n) -> new CommentState(rs.getLong("post_id"), rs.getLong("user_id"),
				(Long)rs.getObject("parent_id"), rs.getString("status"), rs.getBoolean("deleted"))).stream().findFirst();
	}

	/** @return 지웠으면 true (이미 지운 댓글이면 false) */
	public boolean softDelete(Long commentId) {
		return jdbc.update("UPDATE comments SET deleted_at = now() WHERE id = :id AND deleted_at IS NULL",
			Map.of("id", commentId)) == 1;
	}

	public void addCommentCount(Long postId, int diff) {
		jdbc.update("UPDATE posts SET comment_count = GREATEST(comment_count + :diff, 0) WHERE id = :id",
			Map.of("id", postId, "diff", diff));
	}

	/** @return 새로 좋아요했으면 true */
	public boolean like(Long commentId, Long userId) {
		int inserted = jdbc.update("""
				INSERT INTO comment_likes (comment_id, user_id) VALUES (:commentId, :userId) ON CONFLICT DO NOTHING
				""", Map.of("commentId", commentId, "userId", userId));
		if (inserted == 1) {
			jdbc.update("UPDATE comments SET like_count = like_count + 1 WHERE id = :id", Map.of("id", commentId));
		}
		return inserted == 1;
	}

	/** @return 좋아요를 취소했으면 true */
	public boolean unlike(Long commentId, Long userId) {
		int deleted = jdbc.update("DELETE FROM comment_likes WHERE comment_id = :commentId AND user_id = :userId",
			Map.of("commentId", commentId, "userId", userId));
		if (deleted == 1) {
			jdbc.update("UPDATE comments SET like_count = GREATEST(like_count - 1, 0) WHERE id = :id",
				Map.of("id", commentId));
		}
		return deleted == 1;
	}

	public int likeCount(Long commentId) {
		Integer count = jdbc.queryForObject("SELECT like_count FROM comments WHERE id = :id", Map.of("id", commentId),
			Integer.class);
		return count == null ? 0 : count;
	}
}
