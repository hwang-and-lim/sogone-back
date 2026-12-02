package org.example.sogone.wishlist.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.wishlist.dto.WishlistFilter;
import org.example.sogone.wishlist.dto.WishlistItem;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 들어볼래요(wishlist_items)·담긴 수(track_stats.wishlist_count, posts.wishlist_count)·듣기 기록(listen_events) */
@Repository
@RequiredArgsConstructor
public class WishlistRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public Optional<Long> findTrackId(String appleId) {
		return jdbc.query("SELECT id FROM tracks WHERE apple_id = :appleId", Map.of("appleId", appleId),
			(rs, n) -> rs.getLong("id")).stream().findFirst();
	}

	/**
	 * 담기. 이미 평가한 곡이면 rated_at을 바로 채워 "평가 안 한 곡" 필터에서 빠지게 한다.
	 * @return 새로 담았으면 true (이미 담겨 있으면 false)
	 */
	public boolean add(Long userId, Long trackId, String source) {
		int inserted = jdbc.update("""
				INSERT INTO wishlist_items (user_id, track_id, source, rated_at)
				VALUES (:userId, :trackId, :source,
				        (SELECT updated_at FROM track_ratings WHERE user_id = :userId AND track_id = :trackId))
				ON CONFLICT (user_id, track_id) DO NOTHING
				""",
			new MapSqlParameterSource().addValue("userId", userId).addValue("trackId", trackId).addValue("source", source));
		if (inserted == 1) {
			applyTrackWishlistCount(trackId, 1);
		}
		return inserted == 1;
	}

	/** @return 뺐으면 true */
	public boolean remove(Long userId, Long trackId) {
		int deleted = jdbc.update("DELETE FROM wishlist_items WHERE user_id = :userId AND track_id = :trackId",
			Map.of("userId", userId, "trackId", trackId));
		if (deleted == 1) {
			applyTrackWishlistCount(trackId, -1);
		}
		return deleted == 1;
	}

	public void incrementPostWishlistCount(Long postId) {
		jdbc.update("UPDATE posts SET wishlist_count = wishlist_count + 1 WHERE id = :id AND deleted_at IS NULL",
			Map.of("id", postId));
	}

	public boolean hasRated(Long userId, Long trackId) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM track_ratings WHERE user_id = :userId AND track_id = :trackId)",
			Map.of("userId", userId, "trackId", trackId), Boolean.class));
	}

	public List<WishlistItem> findItems(Long userId, WishlistFilter filter, int limit, long offset) {
		return jdbc.query("""
				SELECT t.apple_id, t.title, t.artist_display_name, t.preview_url, t.available,
				       a.title AS album_title, a.artwork_url, w.source, w.created_at, r.score
				FROM wishlist_items w
				JOIN tracks t ON t.id = w.track_id
				JOIN albums a ON a.id = t.album_id
				LEFT JOIN track_ratings r ON r.user_id = w.user_id AND r.track_id = w.track_id
				WHERE w.user_id = :userId
				""" + condition(filter) + """
				ORDER BY w.created_at DESC, w.track_id DESC
				LIMIT :limit OFFSET :offset
				""",
			Map.of("userId", userId, "limit", limit, "offset", offset),
			(rs, n) -> new WishlistItem(
				new TrackCard.Track(rs.getString("apple_id"), rs.getString("title"), rs.getString("artist_display_name"),
					rs.getString("album_title"), rs.getString("artwork_url"),
					rs.getBoolean("available") ? rs.getString("preview_url") : null),
				rs.getString("source"),
				rs.getTimestamp("created_at").toInstant(),
				(Integer)rs.getObject("score")));
	}

	public long count(Long userId, WishlistFilter filter) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM wishlist_items w WHERE w.user_id = :userId " + condition(filter),
			Map.of("userId", userId), Long.class);
		return count == null ? 0 : count;
	}

	public void saveListenEvent(Long userId, Long trackId, String appleId, String eventType, String service,
		String screen, String platform) {
		jdbc.update("""
				INSERT INTO listen_events (user_id, track_id, apple_id, event_type, service, screen, platform)
				VALUES (:userId, :trackId, :appleId, :eventType, :service, :screen, :platform)
				""",
			new MapSqlParameterSource().addValue("userId", userId).addValue("trackId", trackId)
				.addValue("appleId", appleId).addValue("eventType", eventType).addValue("service", service)
				.addValue("screen", screen).addValue("platform", platform));
	}

	private static String condition(WishlistFilter filter) {
		return switch (filter) {
			case ALL -> "";
			case UNRATED -> " AND w.rated_at IS NULL ";
			case RATED -> " AND w.rated_at IS NOT NULL ";
		};
	}

	/** 곡 통계 행이 없으면 만든다 (히스토그램은 0으로) */
	private void applyTrackWishlistCount(Long trackId, int diff) {
		jdbc.update("""
				INSERT INTO track_stats (track_id, wishlist_count, rating_hist)
				VALUES (:trackId, GREATEST(:diff, 0), array_fill(0, ARRAY[10]))
				ON CONFLICT (track_id) DO UPDATE SET
					wishlist_count = GREATEST(track_stats.wishlist_count + :diff, 0),
					updated_at     = now()
				""", Map.of("trackId", trackId, "diff", diff));
	}
}
