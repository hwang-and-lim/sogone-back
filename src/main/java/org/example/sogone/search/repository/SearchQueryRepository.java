package org.example.sogone.search.repository;

import java.util.List;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.search.dto.SearchItems.AlbumItem;
import org.example.sogone.search.dto.SearchItems.ArtistItem;
import org.example.sogone.search.dto.SearchItems.TrackItem;
import org.example.sogone.search.dto.SearchItems.UserItem;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * DB 검색 (부분 일치, 대소문자 무시).
 * - 검색어의 %, _, \ 는 LIKE 특수문자라 이스케이프한다 ("100%"를 검색하면 "100%"가 들어간 것만)
 * - 정렬: 앞부분이 일치하는 것 먼저 → (곡은) 평가 수 많은 순 → id
 * 지금은 ILIKE '%q%' (인덱스를 못 씀). 데이터가 커지면 pg_trgm 인덱스를 추가한다
 */
@Repository
@RequiredArgsConstructor
public class SearchQueryRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** @param withInstrumental false면 반주 버전을 뺀다 */
	public List<TrackItem> searchTracks(String q, int limit, boolean withInstrumental) {
		return jdbc.query("""
				SELECT t.apple_id, t.title, t.artist_display_name, t.preview_url, t.available,
				       a.title AS album_title, a.artwork_url,
				       COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.rating_sum, 0) AS rating_sum
				FROM tracks t
				JOIN albums a ON a.id = t.album_id
				LEFT JOIN track_stats s ON s.track_id = t.id
				WHERE (t.title ILIKE :contains ESCAPE '\\' OR t.artist_display_name ILIKE :contains ESCAPE '\\')
				  AND (:withInstrumental OR NOT t.instrumental)
				ORDER BY (t.title ILIKE :prefix ESCAPE '\\') DESC, COALESCE(s.rating_count, 0) DESC, t.id DESC
				LIMIT :limit
				""",
			params(q, limit).addValue("withInstrumental", withInstrumental),
			(rs, rowNum) -> new TrackItem(
				rs.getString("apple_id"),
				rs.getString("title"),
				rs.getString("artist_display_name"),
				rs.getString("album_title"),
				rs.getString("artwork_url"),
				rs.getBoolean("available") ? rs.getString("preview_url") : null,
				RatingSummary.of(rs.getInt("rating_count"), rs.getLong("rating_sum"))));
	}

	public List<AlbumItem> searchAlbums(String q, int limit) {
		return jdbc.query("""
				SELECT apple_id, title, artist_display_name, release_date, artwork_url
				FROM albums
				WHERE title ILIKE :contains ESCAPE '\\' OR artist_display_name ILIKE :contains ESCAPE '\\'
				ORDER BY (title ILIKE :prefix ESCAPE '\\') DESC, release_date DESC NULLS LAST, id DESC
				LIMIT :limit
				""",
			params(q, limit),
			(rs, rowNum) -> new AlbumItem(
				rs.getString("apple_id"),
				rs.getString("title"),
				rs.getString("artist_display_name"),
				rs.getObject("release_date", java.time.LocalDate.class),
				rs.getString("artwork_url")));
	}

	public List<ArtistItem> searchArtists(String q, int limit) {
		return jdbc.query("""
				SELECT apple_id, name, artwork_url
				FROM artists
				WHERE name ILIKE :contains ESCAPE '\\'
				ORDER BY (name ILIKE :prefix ESCAPE '\\') DESC, id DESC
				LIMIT :limit
				""",
			params(q, limit),
			(rs, rowNum) -> new ArtistItem(rs.getString("apple_id"), rs.getString("name"), rs.getString("artwork_url")));
	}

	/**
	 * 사용자 검색 (닉네임). 탈퇴한 사용자, 나와 차단 관계(내가 차단했거나 나를 차단한)인 사용자는 뺀다
	 * @param viewerId 검색하는 사용자 (비로그인이면 null → 차단 조건 없음)
	 */
	public List<UserItem> searchUsers(String q, Long viewerId, int limit, long offset) {
		return jdbc.query("""
				SELECT u.id, u.nickname, u.profile_image_url
				""" + userConditions() + """
				ORDER BY (u.nickname ILIKE :prefix ESCAPE '\\') DESC, u.id
				LIMIT :limit OFFSET :offset
				""",
			params(q, limit).addValue("viewerId", viewerId).addValue("offset", offset),
			(rs, rowNum) -> new UserItem(rs.getLong("id"), rs.getString("nickname"), rs.getString("profile_image_url")));
	}

	public long countUsers(String q, Long viewerId) {
		Long count = jdbc.queryForObject("SELECT count(*) " + userConditions(),
			params(q, 0).addValue("viewerId", viewerId), Long.class);
		return count == null ? 0 : count;
	}

	private String userConditions() {
		return """
			FROM users u
			WHERE u.nickname ILIKE :contains ESCAPE '\\'
			  AND u.deleted_at IS NULL
			  AND u.status <> 'DELETED'
			  AND (CAST(:viewerId AS BIGINT) IS NULL OR NOT EXISTS (
			        SELECT 1 FROM user_blocks b
			        WHERE (b.blocker_id = :viewerId AND b.blocked_id = u.id)
			           OR (b.blocker_id = u.id AND b.blocked_id = :viewerId)))
			""";
	}

	private MapSqlParameterSource params(String q, int limit) {
		String escaped = escapeLike(q);
		return new MapSqlParameterSource()
			.addValue("contains", "%" + escaped + "%")
			.addValue("prefix", escaped + "%")
			.addValue("limit", limit);
	}

	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}
}
