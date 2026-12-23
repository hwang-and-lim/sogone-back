package org.example.sogone.user.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.example.sogone.music.dto.GenreSummary;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.user.dto.FavoriteTrackItem;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 인생곡(user_favorite_tracks)·즐겨찾는 장르(user_favorite_genres) */
@Repository
@RequiredArgsConstructor
public class FavoriteRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public List<FavoriteTrackItem> findFavoriteTracks(Long userId) {
		return jdbc.query("""
				SELECT f.position, t.apple_id, t.title, t.artist_display_name, t.preview_url, t.available,
				       a.title AS album_title, a.artwork_url
				FROM user_favorite_tracks f
				JOIN tracks t ON t.id = f.track_id
				JOIN albums a ON a.id = t.album_id
				WHERE f.user_id = :userId
				ORDER BY f.position
				""",
			Map.of("userId", userId),
			(rs, n) -> new FavoriteTrackItem(rs.getInt("position"), new TrackCard.Track(
				rs.getString("apple_id"), rs.getString("title"), rs.getString("artist_display_name"),
				rs.getString("album_title"), rs.getString("artwork_url"),
				rs.getBoolean("available") ? rs.getString("preview_url") : null)));
	}

	/** 지금 인생곡의 곡 id → source (원래 있던 곡은 source를 유지하기 위해) */
	public Map<Long, String> findFavoriteSources(Long userId) {
		Map<Long, String> sources = new HashMap<>();
		jdbc.query("SELECT track_id, source FROM user_favorite_tracks WHERE user_id = :userId", Map.of("userId", userId),
			(RowCallbackHandler)rs -> sources.put(rs.getLong("track_id"), rs.getString("source")));
		return sources;
	}

	/** 인생곡을 통째로 바꾼다 (position = 보낸 순서) */
	public void replaceFavoriteTracks(Long userId, List<Long> trackIds, List<String> sources) {
		jdbc.update("DELETE FROM user_favorite_tracks WHERE user_id = :userId", Map.of("userId", userId));
		if (trackIds.isEmpty()) {
			return;
		}
		SqlParameterSource[] batch = IntStream.range(0, trackIds.size())
			.mapToObj(i -> new MapSqlParameterSource().addValue("userId", userId).addValue("trackId", trackIds.get(i))
				.addValue("position", i + 1).addValue("source", sources.get(i)))
			.toArray(SqlParameterSource[]::new);
		jdbc.batchUpdate("""
				INSERT INTO user_favorite_tracks (user_id, track_id, position, source)
				VALUES (:userId, :trackId, :position, :source)
				""", batch);
	}

	public List<GenreSummary> findFavoriteGenres(Long userId) {
		return jdbc.query("""
				SELECT g.id, g.name, g.slug FROM user_favorite_genres f JOIN genres g ON g.id = f.genre_id
				WHERE f.user_id = :userId ORDER BY f.sort_order
				""",
			Map.of("userId", userId), (rs, n) -> new GenreSummary(rs.getLong("id"), rs.getString("name"), rs.getString("slug")));
	}

	/** 활성 장르 수 (없는·비활성 장르가 섞였는지 확인) */
	public int countActiveGenres(List<Long> genreIds) {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM genres WHERE id IN (:ids) AND is_active = true",
			Map.of("ids", genreIds), Integer.class);
		return count == null ? 0 : count;
	}

	public void replaceFavoriteGenres(Long userId, List<Long> genreIds) {
		jdbc.update("DELETE FROM user_favorite_genres WHERE user_id = :userId", Map.of("userId", userId));
		SqlParameterSource[] batch = IntStream.range(0, genreIds.size())
			.mapToObj(i -> new MapSqlParameterSource().addValue("userId", userId).addValue("genreId", genreIds.get(i))
				.addValue("sortOrder", i + 1))
			.toArray(SqlParameterSource[]::new);
		jdbc.batchUpdate("INSERT INTO user_favorite_genres (user_id, genre_id, sort_order) VALUES (:userId, :genreId, :sortOrder)",
			batch);
	}
}
