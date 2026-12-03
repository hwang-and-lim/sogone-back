package org.example.sogone.community.repository;

import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 글 좋아요 (post_likes, posts.like_count) */
@Repository
@RequiredArgsConstructor
public class PostLikeRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** @return 새로 좋아요했으면 true (이미 했으면 false, 수는 그대로) */
	public boolean like(Long postId, Long userId) {
		int inserted = jdbc.update("""
				INSERT INTO post_likes (post_id, user_id) VALUES (:postId, :userId) ON CONFLICT DO NOTHING
				""", Map.of("postId", postId, "userId", userId));
		if (inserted == 1) {
			jdbc.update("UPDATE posts SET like_count = like_count + 1 WHERE id = :id", Map.of("id", postId));
		}
		return inserted == 1;
	}

	/** @return 좋아요를 취소했으면 true */
	public boolean unlike(Long postId, Long userId) {
		int deleted = jdbc.update("DELETE FROM post_likes WHERE post_id = :postId AND user_id = :userId",
			Map.of("postId", postId, "userId", userId));
		if (deleted == 1) {
			jdbc.update("UPDATE posts SET like_count = GREATEST(like_count - 1, 0) WHERE id = :id", Map.of("id", postId));
		}
		return deleted == 1;
	}

	public int likeCount(Long postId) {
		Integer count = jdbc.queryForObject("SELECT like_count FROM posts WHERE id = :id", Map.of("id", postId),
			Integer.class);
		return count == null ? 0 : count;
	}
}
