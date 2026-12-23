package org.example.sogone.community.repository;

import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.example.sogone.community.dto.CommentItem;
import org.example.sogone.community.dto.CommentSort;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.user.dto.UserSummary;
import org.example.sogone.user.repository.BlockedUsers;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 댓글 목록 조립 (API 문서 12-6).
 * 최상위 댓글로 페이지를 나누고, 그 페이지의 대댓글·곡·내 좋아요를 묶음으로 한 번에 가져온다.
 * 삭제(또는 운영자 삭제 REMOVED)된 댓글은 보이는 대댓글이 있을 때만 자리를 남긴다
 */
@Repository
@RequiredArgsConstructor
public class CommentQuery {
	private final NamedParameterJdbcTemplate jdbc;

	/** 보이는 대댓글 조건 (c = 대댓글) */
	private static final String VISIBLE_REPLY = """
		c.deleted_at IS NULL AND c.status <> 'REMOVED'
		""" + BlockedUsers.excludeFor("c.user_id");

	/** 목록에 나올 최상위 댓글 조건 (c = 최상위 댓글) */
	private static final String LISTED_TOP_LEVEL = """
		c.post_id = :postId AND c.parent_id IS NULL
		""" + BlockedUsers.excludeFor("c.user_id") + """
		AND ((c.deleted_at IS NULL AND c.status <> 'REMOVED') OR EXISTS (
		      SELECT 1 FROM comments r WHERE r.parent_id = c.id AND r.deleted_at IS NULL AND r.status <> 'REMOVED'
		""" + BlockedUsers.excludeFor("r.user_id") + "))";

	public List<Long> findTopLevelIds(Long postId, CommentSort sort, Long viewerId, int page, int size) {
		String order = sort == CommentSort.POPULAR
			? " ORDER BY c.like_count DESC, c.created_at, c.id"
			: " ORDER BY c.created_at, c.id";
		return jdbc.queryForList("SELECT c.id FROM comments c WHERE " + LISTED_TOP_LEVEL + order
				+ " LIMIT :size OFFSET :offset",
			params(viewerId).addValue("postId", postId).addValue("size", size).addValue("offset", (long)page * size),
			Long.class);
	}

	public long countTopLevel(Long postId, Long viewerId) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM comments c WHERE " + LISTED_TOP_LEVEL,
			params(viewerId).addValue("postId", postId), Long.class);
		return count == null ? 0 : count;
	}

	/** 최상위 댓글들과 그 대댓글 (ids 순서 그대로) */
	public List<CommentItem> threads(List<Long> topLevelIds, Long viewerId) {
		if (topLevelIds.isEmpty()) {
			return List.of();
		}
		Map<Long, Row> rows = new LinkedHashMap<>();
		jdbc.query(SELECT + """
				WHERE c.id IN (:ids)
				   OR (c.parent_id IN (:ids) AND""" + " " + VISIBLE_REPLY + """
				)
				ORDER BY c.created_at, c.id
				""", params(viewerId).addValue("ids", topLevelIds),
			(RowCallbackHandler)rs -> rows.put(rs.getLong("id"), row(rs)));

		Map<Long, List<TrackCard.Track>> tracks = tracks(List.copyOf(rows.keySet()));
		Map<Long, List<CommentItem>> replies = new HashMap<>();
		rows.values().stream().filter(r -> r.parentId != null).forEach(r -> replies
			.computeIfAbsent(r.parentId, k -> new ArrayList<>()).add(item(r, tracks, viewerId, null)));

		return topLevelIds.stream().filter(rows::containsKey)
			.map(id -> item(rows.get(id), tracks, viewerId, replies.getOrDefault(id, List.of())))
			.toList();
	}

	/** 댓글 하나 (쓰기 응답용). 최상위 댓글이면 replies는 빈 목록, 대댓글이면 없음 */
	public CommentItem one(Long commentId, Long viewerId) {
		Row row = jdbc.query(SELECT + "WHERE c.id = :id", params(viewerId).addValue("id", commentId),
			(rs, n) -> row(rs)).getFirst();
		return item(row, tracks(List.of(commentId)), viewerId, row.parentId == null ? List.of() : null);
	}

	/**
	 * 글마다 베스트 답변: 좋아요 1개 이상인 정상 최상위 댓글 중 가장 많은 것 (같으면 먼저 쓴 댓글).
	 * 차단 관계 사용자의 댓글은 뺀다
	 */
	public Map<Long, CommentItem> bestComments(List<Long> postIds, Long viewerId) {
		if (postIds.isEmpty()) {
			return Map.of();
		}
		List<Row> best = jdbc.query("""
				SELECT DISTINCT ON (c.post_id) c.id, c.post_id, c.parent_id, c.user_id, u.nickname, u.profile_image_url,
				       c.body, c.status, c.like_count, c.deleted_at IS NOT NULL AS deleted, c.created_at,
				       EXISTS (SELECT 1 FROM comment_likes l WHERE l.comment_id = c.id AND l.user_id = :viewerId) AS liked
				FROM comments c JOIN users u ON u.id = c.user_id
				WHERE c.post_id IN (:postIds) AND c.parent_id IS NULL AND c.like_count >= 1 AND c.deleted_at IS NULL AND c.status = 'NORMAL'
				""" + BlockedUsers.excludeFor("c.user_id") + """
				ORDER BY c.post_id, c.like_count DESC, c.created_at, c.id
				""", params(viewerId).addValue("postIds", postIds), (rs, n) -> row(rs));
		Map<Long, List<TrackCard.Track>> tracks = tracks(best.stream().map(r -> r.id).toList());
		Map<Long, CommentItem> byPost = new HashMap<>();
		best.forEach(r -> byPost.put(r.postId, item(r, tracks, viewerId, null)));
		return byPost;
	}

	/* ========================= 조립 ========================= */

	private static final String SELECT = """
		SELECT c.id, c.post_id, c.parent_id, c.user_id, u.nickname, u.profile_image_url, c.body, c.status,
		       c.like_count, (c.deleted_at IS NOT NULL OR c.status = 'REMOVED') AS deleted, c.created_at,
		       EXISTS (SELECT 1 FROM comment_likes l WHERE l.comment_id = c.id AND l.user_id = :viewerId) AS liked
		FROM comments c JOIN users u ON u.id = c.user_id
		""";

	private Map<Long, List<TrackCard.Track>> tracks(List<Long> commentIds) {
		Map<Long, List<TrackCard.Track>> tracks = new HashMap<>();
		if (commentIds.isEmpty()) {
			return tracks;
		}
		jdbc.query("""
				SELECT ct.comment_id, t.apple_id, t.title, t.artist_display_name, t.preview_url, t.available,
				       a.title AS album_title, a.artwork_url
				FROM comment_tracks ct
				JOIN tracks t ON t.id = ct.track_id
				JOIN albums a ON a.id = t.album_id
				WHERE ct.comment_id IN (:ids)
				ORDER BY ct.comment_id, ct.position
				""", Map.of("ids", commentIds), (RowCallbackHandler)rs -> tracks
			.computeIfAbsent(rs.getLong("comment_id"), k -> new ArrayList<>())
			.add(new TrackCard.Track(rs.getString("apple_id"), rs.getString("title"), rs.getString("artist_display_name"),
				rs.getString("album_title"), rs.getString("artwork_url"),
				rs.getBoolean("available") ? rs.getString("preview_url") : null)));
		return tracks;
	}

	private Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
		return new Row(rs.getLong("id"), rs.getLong("post_id"), (Long)rs.getObject("parent_id"),
			new UserSummary(rs.getLong("user_id"), rs.getString("nickname"), rs.getString("profile_image_url")),
			rs.getString("body"), rs.getString("status"), rs.getInt("like_count"), rs.getBoolean("deleted"),
			rs.getTimestamp("created_at").toInstant(), rs.getBoolean("liked"));
	}

	/** 삭제된 댓글(운영자 삭제 포함)은 자리만, 블라인드된 댓글은 안내 문구로 본문을 가린다 */
	private CommentItem item(Row r, Map<Long, List<TrackCard.Track>> tracks, Long viewerId, List<CommentItem> replies) {
		if (r.deleted || "REMOVED".equals(r.status)) {
			return new CommentItem(r.id, null, CommentItem.DELETED_BODY, List.of(), r.likeCount, false, false, true,
				r.createdAt, replies);
		}
		boolean blinded = "BLINDED".equals(r.status);
		return new CommentItem(r.id, r.user, blinded ? CommentItem.BLINDED_BODY : r.body,
			blinded ? List.of() : tracks.getOrDefault(r.id, List.of()), r.likeCount, r.liked,
			r.user.userId().equals(viewerId), false, r.createdAt, replies);
	}

	private MapSqlParameterSource params(Long viewerId) {
		return new MapSqlParameterSource().addValue("viewerId", viewerId, Types.BIGINT);
	}

	private record Row(Long id, Long postId, Long parentId, UserSummary user, String body, String status,
	                   int likeCount, boolean deleted, Instant createdAt, boolean liked) {
	}
}
