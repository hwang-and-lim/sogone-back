package org.example.sogone.community.repository;

import java.util.Map;
import java.util.Optional;

import org.example.sogone.community.dto.PostType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 글 쓰기·수정·삭제 (posts, post_tracks, post_tags, user_stats.recommended_track_count) */
@Repository
@RequiredArgsConstructor
public class PostRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public Long insert(Long userId, PostType type, Long genreId, boolean genreAuto, String title, String body) {
		return jdbc.queryForObject("""
				INSERT INTO posts (user_id, type, genre_id, genre_auto, title, body)
				VALUES (:userId, :type, :genreId, :genreAuto, :title, :body) RETURNING id
				""",
			new MapSqlParameterSource().addValue("userId", userId).addValue("type", type.name())
				.addValue("genreId", genreId).addValue("genreAuto", genreAuto)
				.addValue("title", title).addValue("body", body),
			Long.class);
	}

	/** 수정. null인 값은 그대로 둔다 */
	public void update(Long postId, String title, String body, Long genreId, Boolean genreAuto) {
		jdbc.update("""
				UPDATE posts SET
					title      = COALESCE(:title, title),
					body       = COALESCE(:body, body),
					genre_id   = COALESCE(:genreId, genre_id),
					genre_auto = COALESCE(:genreAuto, genre_auto),
					updated_at = now()
				WHERE id = :id
				""",
			new MapSqlParameterSource().addValue("id", postId)
				.addValue("title", title, java.sql.Types.VARCHAR).addValue("body", body, java.sql.Types.VARCHAR)
				.addValue("genreId", genreId, java.sql.Types.BIGINT)
				.addValue("genreAuto", genreAuto, java.sql.Types.BOOLEAN));
	}

	public void softDelete(Long postId) {
		jdbc.update("UPDATE posts SET deleted_at = now() WHERE id = :id AND deleted_at IS NULL", Map.of("id", postId));
	}

	public Optional<PostState> findState(Long postId, boolean forUpdate) {
		return jdbc.query("SELECT user_id, type, status, genre_auto, deleted_at IS NOT NULL AS deleted FROM posts WHERE id = :id"
				+ (forUpdate ? " FOR UPDATE" : ""),
			Map.of("id", postId),
			(rs, n) -> new PostState(rs.getLong("user_id"), PostType.valueOf(rs.getString("type")),
				rs.getString("status"), rs.getBoolean("genre_auto"), rs.getBoolean("deleted"))).stream().findFirst();
	}

	/* ========================= 첨부 ========================= */

	public void insertAttachment(Long postId, int position, Long trackId, Long albumId, Integer authorScore) {
		jdbc.update("""
				INSERT INTO post_tracks (post_id, position, track_id, album_id, author_score)
				VALUES (:postId, :position, :trackId, :albumId, :score)
				""",
			new MapSqlParameterSource().addValue("postId", postId).addValue("position", position)
				.addValue("trackId", trackId, java.sql.Types.BIGINT).addValue("albumId", albumId, java.sql.Types.BIGINT)
				.addValue("score", authorScore, java.sql.Types.INTEGER));
	}

	public void deleteAttachments(Long postId) {
		jdbc.update("DELETE FROM post_tracks WHERE post_id = :id", Map.of("id", postId));
	}

	public int countTrackAttachments(Long postId) {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM post_tracks WHERE post_id = :id AND track_id IS NOT NULL",
			Map.of("id", postId), Integer.class);
		return count == null ? 0 : count;
	}

	/** 작성자가 곡·앨범에 준 별점 (author_score로 복사) */
	public Optional<Integer> findAuthorScore(Long userId, Long trackId, Long albumId) {
		String sql = trackId != null
			? "SELECT score FROM track_ratings WHERE user_id = :userId AND track_id = :id"
			: "SELECT score FROM album_ratings WHERE user_id = :userId AND album_id = :id";
		return jdbc.queryForList(sql, Map.of("userId", userId, "id", trackId != null ? trackId : albumId), Integer.class)
			.stream().findFirst();
	}

	/* ========================= 장르 ========================= */

	public boolean isActiveGenre(Long genreId) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM genres WHERE id = :id AND is_active)", Map.of("id", genreId), Boolean.class));
	}

	/** 곡의 대표 장르. track_genres에 대표 장르가 없으면 앨범의 대표 장르 */
	public Long findTrackGenreId(Long trackId) {
		return jdbc.queryForObject("""
				SELECT COALESCE(
					(SELECT genre_id FROM track_genres WHERE track_id = :id AND is_primary LIMIT 1),
					(SELECT a.primary_genre_id FROM tracks t JOIN albums a ON a.id = t.album_id WHERE t.id = :id))
				""", Map.of("id", trackId), Long.class);
	}

	public Long findAlbumGenreId(Long albumId) {
		return jdbc.queryForObject("SELECT primary_genre_id FROM albums WHERE id = :id", Map.of("id", albumId), Long.class);
	}

	/* ========================= 태그·통계 ========================= */

	public void insertTag(Long postId, Long tagId) {
		jdbc.update("INSERT INTO post_tags (post_id, tag_id) VALUES (:postId, :tagId) ON CONFLICT DO NOTHING",
			Map.of("postId", postId, "tagId", tagId));
	}

	public void deleteTags(Long postId) {
		jdbc.update("DELETE FROM post_tags WHERE post_id = :id", Map.of("id", postId));
	}

	/** 추천한 곡 수 증감 (RECOMMEND 글의 첨부 곡 수) */
	public void addRecommendedTracks(Long userId, int diff) {
		if (diff == 0) {
			return;
		}
		jdbc.update("""
				INSERT INTO user_stats (user_id, recommended_track_count) VALUES (:userId, GREATEST(:diff, 0))
				ON CONFLICT (user_id) DO UPDATE SET
					recommended_track_count = GREATEST(user_stats.recommended_track_count + :diff, 0),
					updated_at = now()
				""", Map.of("userId", userId, "diff", diff));
	}
}
