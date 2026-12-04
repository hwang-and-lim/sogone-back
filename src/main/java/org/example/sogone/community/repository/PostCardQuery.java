package org.example.sogone.community.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.community.dto.CommentItem;
import org.example.sogone.community.dto.PostAttachment;
import org.example.sogone.community.dto.PostAuthor;
import org.example.sogone.community.dto.PostCard;
import org.example.sogone.community.dto.PostDetail;
import org.example.sogone.community.dto.PostType;
import org.example.sogone.music.dto.GenreSummary;
import org.example.sogone.music.dto.RatingDetail;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.tag.dto.TagSummary;
import org.example.sogone.user.repository.BlockedUsers;
import org.example.sogone.user.repository.UserRelationRepository;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 글 카드·상세 조립 (API 문서 12-1, 12-3).
 * 목록 API는 페이지에 들어갈 글 id만 먼저 고르고, 카드 조립은 여기서 id 묶음으로 한 번에 한다
 * (글·첨부·태그 쿼리 3번, 글 수만큼 쿼리가 늘지 않게)
 */
@Repository
@RequiredArgsConstructor
public class PostCardQuery {
	public static final int BODY_PREVIEW_LENGTH = 120;

	private final NamedParameterJdbcTemplate jdbc;
	private final CommentQuery commentQuery;

	/** 글 카드 목록 (ids 순서 그대로, 없는 id는 건너뜀) */
	public List<PostCard> cards(List<Long> ids, Long viewerId) {
		Loaded loaded = load(ids, viewerId);
		Map<Long, CommentItem> best = bestComments(loaded, viewerId);
		return ids.stream().filter(loaded.rows::containsKey).map(id -> {
			Row r = loaded.rows.get(id);
			return new PostCard(r.id, r.type, r.genre, r.title, preview(r.body), r.author,
				loaded.attachments(id), loaded.tags(id), r.likeCount, r.commentCount, r.wishlistCount, r.likedByMe,
				best.get(id), r.createdAt);
		}).toList();
	}

	/** 글 상세. 노출 여부(삭제·블라인드)는 호출하는 쪽에서 먼저 판단한다 */
	public Optional<PostDetail> detail(Long id, Long viewerId) {
		Loaded loaded = load(List.of(id), viewerId);
		Map<Long, CommentItem> best = bestComments(loaded, viewerId);
		return Optional.ofNullable(loaded.rows.get(id)).map(r -> new PostDetail(r.id, r.type, r.genre, r.title, r.body,
			r.author, loaded.attachments(id), loaded.tags(id), r.likeCount, r.commentCount, r.wishlistCount,
			r.likedByMe, best.get(id), r.genreAuto, r.author.userId().equals(viewerId), r.status, r.createdAt, r.updatedAt));
	}

	/** 사용자가 쓴 글 id (정상 글만, 최신순, 차단 관계면 비어 있음) */
	public List<Long> findUserPostIds(Long userId, Long viewerId, int page, int size) {
		return jdbc.queryForList("""
				SELECT p.id FROM posts p
				WHERE p.user_id = :userId AND p.status = 'NORMAL' AND p.deleted_at IS NULL
				""" + BlockedUsers.excludeFor("p.user_id") + """
				ORDER BY p.created_at DESC, p.id DESC
				LIMIT :size OFFSET :offset
				""",
			userParams(userId, viewerId).addValue("size", size).addValue("offset", (long)page * size), Long.class);
	}

	public long countUserPosts(Long userId, Long viewerId) {
		Long count = jdbc.queryForObject("""
				SELECT count(*) FROM posts p
				WHERE p.user_id = :userId AND p.status = 'NORMAL' AND p.deleted_at IS NULL
				""" + BlockedUsers.excludeFor("p.user_id"),
			userParams(userId, viewerId), Long.class);
		return count == null ? 0 : count;
	}

	/** 이 곡을 첨부한 글 id (정상 글만, 최신순, 차단 관계 제외) */
	public List<Long> findTrackPostIds(String appleId, Long viewerId, int page, int size) {
		return jdbc.queryForList("SELECT p.id FROM posts p " + TRACK_POSTS
				+ " ORDER BY p.created_at DESC, p.id DESC LIMIT :size OFFSET :offset",
			trackParams(appleId, viewerId).addValue("size", size).addValue("offset", (long)page * size), Long.class);
	}

	public long countTrackPosts(String appleId, Long viewerId) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM posts p " + TRACK_POSTS, trackParams(appleId, viewerId),
			Long.class);
		return count == null ? 0 : count;
	}

	private static final String TRACK_POSTS = """
		WHERE p.status = 'NORMAL' AND p.deleted_at IS NULL
		  AND EXISTS (SELECT 1 FROM post_tracks pt JOIN tracks t ON t.id = pt.track_id
		              WHERE pt.post_id = p.id AND t.apple_id = :appleId)
		""" + BlockedUsers.excludeFor("p.user_id");

	private MapSqlParameterSource trackParams(String appleId, Long viewerId) {
		return new MapSqlParameterSource().addValue("appleId", appleId).addValue("viewerId", viewerId, Types.BIGINT);
	}

	private MapSqlParameterSource userParams(Long userId, Long viewerId) {
		return new MapSqlParameterSource().addValue("userId", userId).addValue("viewerId", viewerId, Types.BIGINT);
	}

	/* ========================= 조립 ========================= */

	/** 베스트 답변은 REQUEST(찾아요) 글에만 */
	private Map<Long, CommentItem> bestComments(Loaded loaded, Long viewerId) {
		List<Long> requestIds = loaded.rows.values().stream()
			.filter(r -> r.type == PostType.REQUEST).map(Row::id).toList();
		return commentQuery.bestComments(requestIds, viewerId);
	}

	private Loaded load(List<Long> ids, Long viewerId) {
		Loaded loaded = new Loaded();
		if (ids.isEmpty()) {
			return loaded;
		}
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("ids", ids)
			.addValue("viewerId", viewerId, Types.BIGINT);

		jdbc.query("""
				SELECT p.id, p.type, p.title, p.body, p.status, p.genre_auto, p.like_count, p.comment_count,
				       p.wishlist_count, p.created_at, p.updated_at,
				       g.id AS genre_id, g.name AS genre_name, g.slug AS genre_slug,
				       u.id AS user_id, u.nickname, u.profile_image_url,
				       COALESCE(s.hit_rating_count, 0) AS hit_count, COALESCE(s.hit_rating_sum, 0) AS hit_sum,
				       EXISTS (SELECT 1 FROM post_likes l WHERE l.post_id = p.id AND l.user_id = :viewerId) AS liked
				FROM posts p
				JOIN genres g ON g.id = p.genre_id
				JOIN users u ON u.id = p.user_id
				LEFT JOIN user_stats s ON s.user_id = u.id
				WHERE p.id IN (:ids)
				""", params, (RowCallbackHandler)rs -> loaded.rows.put(rs.getLong("id"), row(rs)));

		jdbc.query("""
				SELECT pt.post_id, pt.position, pt.author_score,
				       t.apple_id AS t_apple_id, t.title AS t_title, t.artist_display_name AS t_artist,
				       t.preview_url, t.available, ta.title AS t_album_title, ta.artwork_url AS t_artwork,
				       al.apple_id AS a_apple_id, al.title AS a_title, al.artist_display_name AS a_artist,
				       al.artwork_url AS a_artwork,
				       r.score AS my_score, w.track_id IS NOT NULL AS in_wishlist
				FROM post_tracks pt
				LEFT JOIN tracks t ON t.id = pt.track_id
				LEFT JOIN albums ta ON ta.id = t.album_id
				LEFT JOIN albums al ON al.id = pt.album_id
				LEFT JOIN track_ratings r ON r.track_id = pt.track_id AND r.user_id = :viewerId
				LEFT JOIN wishlist_items w ON w.track_id = pt.track_id AND w.user_id = :viewerId
				WHERE pt.post_id IN (:ids)
				ORDER BY pt.post_id, pt.position
				""", params, (RowCallbackHandler)rs -> loaded.attachments
			.computeIfAbsent(rs.getLong("post_id"), k -> new ArrayList<>()).add(attachment(rs)));

		jdbc.query("""
				SELECT pt.post_id, t.id, t.name FROM post_tags pt JOIN tags t ON t.id = pt.tag_id
				WHERE pt.post_id IN (:ids) ORDER BY t.id
				""", params, (RowCallbackHandler)rs -> loaded.tags
			.computeIfAbsent(rs.getLong("post_id"), k -> new ArrayList<>())
			.add(new TagSummary(rs.getLong("id"), rs.getString("name"))));
		return loaded;
	}

	private Row row(ResultSet rs) throws SQLException {
		int hitCount = rs.getInt("hit_count");
		Double hitRate = hitCount < UserRelationRepository.HIT_RATE_MIN_COUNT ? null
			: RatingDetail.screenAverage(hitCount, rs.getLong("hit_sum"));
		return new Row(rs.getLong("id"), PostType.valueOf(rs.getString("type")),
			new GenreSummary(rs.getLong("genre_id"), rs.getString("genre_name"), rs.getString("genre_slug")),
			rs.getString("title"), rs.getString("body"), rs.getString("status"), rs.getBoolean("genre_auto"),
			new PostAuthor(rs.getLong("user_id"), rs.getString("nickname"), rs.getString("profile_image_url"), hitRate),
			rs.getInt("like_count"), rs.getInt("comment_count"), rs.getInt("wishlist_count"), rs.getBoolean("liked"),
			rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
	}

	private PostAttachment attachment(ResultSet rs) throws SQLException {
		Integer authorScore = (Integer)rs.getObject("author_score");
		if (rs.getString("t_apple_id") != null) {
			TrackCard.Track track = new TrackCard.Track(rs.getString("t_apple_id"), rs.getString("t_title"),
				rs.getString("t_artist"), rs.getString("t_album_title"), rs.getString("t_artwork"),
				rs.getBoolean("available") ? rs.getString("preview_url") : null);
			return new PostAttachment(rs.getInt("position"), "TRACK", track, null, authorScore,
				(Integer)rs.getObject("my_score"), rs.getBoolean("in_wishlist"));
		}
		PostAttachment.Album album = new PostAttachment.Album(rs.getString("a_apple_id"), rs.getString("a_title"),
			rs.getString("a_artist"), rs.getString("a_artwork"));
		return new PostAttachment(rs.getInt("position"), "ALBUM", null, album, authorScore, null, null);
	}

	private static String preview(String body) {
		if (body.codePointCount(0, body.length()) <= BODY_PREVIEW_LENGTH) {
			return body;
		}
		return body.substring(0, body.offsetByCodePoints(0, BODY_PREVIEW_LENGTH));   // 이모지가 반으로 잘리지 않게
	}

	private record Row(Long id, PostType type, GenreSummary genre, String title, String body, String status,
	                   boolean genreAuto, PostAuthor author, int likeCount, int commentCount, int wishlistCount,
	                   boolean likedByMe, Instant createdAt, Instant updatedAt) {
	}

	private static class Loaded {
		final Map<Long, Row> rows = new HashMap<>();
		final Map<Long, List<PostAttachment>> attachments = new HashMap<>();
		final Map<Long, List<TagSummary>> tags = new HashMap<>();

		List<PostAttachment> attachments(Long id) {
			return attachments.getOrDefault(id, List.of());
		}

		List<TagSummary> tags(Long id) {
			return tags.getOrDefault(id, List.of());
		}
	}
}
