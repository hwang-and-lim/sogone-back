package org.example.sogone.onboarding.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.example.sogone.music.dto.ArtistCard;
import org.example.sogone.music.dto.GenreSummary;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 온보딩 아티스트·완료 저장 */
@Repository
@RequiredArgsConstructor
public class OnboardingRepository {
	public static final int ARTISTS_PER_GENRE = 12;

	private final NamedParameterJdbcTemplate jdbc;

	/** 활성 장르만, 요청한 순서 그대로 (없는·비활성 장르는 빠진다) */
	public List<GenreSummary> findActiveGenres(List<Long> genreIds) {
		if (genreIds.isEmpty()) {
			return List.of();
		}
		Map<Long, GenreSummary> byId = new java.util.HashMap<>();
		jdbc.query("SELECT id, name, slug FROM genres WHERE id IN (:ids) AND is_active = true",
			Map.of("ids", genreIds),
			(org.springframework.jdbc.core.RowCallbackHandler)rs -> byId.put(rs.getLong("id"),
				new GenreSummary(rs.getLong("id"), rs.getString("name"), rs.getString("slug"))));
		List<GenreSummary> ordered = new ArrayList<>();
		genreIds.stream().distinct().filter(byId::containsKey).forEach(id -> ordered.add(byId.get(id)));
		return ordered;
	}

	public List<ArtistCard> findActiveArtists(Long genreId) {
		return jdbc.query("""
				SELECT a.apple_id, a.name, a.artwork_url
				FROM onboarding_artists o
				JOIN artists a ON a.id = o.artist_id
				WHERE o.genre_id = :genreId AND o.is_active = true
				ORDER BY o.sort_order, a.id
				LIMIT :limit
				""",
			Map.of("genreId", genreId, "limit", ARTISTS_PER_GENRE),
			(rs, n) -> new ArtistCard(rs.getString("apple_id"), rs.getString("name"), rs.getString("artwork_url")));
	}

	public int countArtists(Long genreId) {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM onboarding_artists WHERE genre_id = :genreId",
			Map.of("genreId", genreId), Integer.class);
		return count == null ? 0 : count;
	}

	public void addArtist(Long genreId, Long artistId, int sortOrder) {
		jdbc.update("""
				INSERT INTO onboarding_artists (genre_id, artist_id, sort_order)
				VALUES (:genreId, :artistId, :sortOrder)
				ON CONFLICT (artist_id, genre_id) DO NOTHING
				""",
			Map.of("genreId", genreId, "artistId", artistId, "sortOrder", sortOrder));
	}

	/** 온보딩 완료 여부를 잠그고 확인 (같은 사용자의 중복 완료 요청 방지) */
	public boolean lockAndCheckOnboarded(Long userId) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT onboarded_at IS NOT NULL FROM users WHERE id = :userId FOR UPDATE",
			Map.of("userId", userId), Boolean.class));
	}

	public void saveFavoriteGenres(Long userId, List<Long> genreIds) {
		jdbc.update("DELETE FROM user_favorite_genres WHERE user_id = :userId", Map.of("userId", userId));
		SqlParameterSource[] batch = IntStream.range(0, genreIds.size())
			.mapToObj(i -> new MapSqlParameterSource()
				.addValue("userId", userId).addValue("genreId", genreIds.get(i)).addValue("sortOrder", i + 1))
			.toArray(SqlParameterSource[]::new);
		jdbc.batchUpdate("INSERT INTO user_favorite_genres (user_id, genre_id, sort_order) VALUES (:userId, :genreId, :sortOrder)",
			batch);
	}

	/** 인생곡 position 1~n (기존 인생곡은 지우고 다시 쓴다) */
	public void saveFavoriteTracks(Long userId, List<Long> trackIds, List<String> sources) {
		jdbc.update("DELETE FROM user_favorite_tracks WHERE user_id = :userId", Map.of("userId", userId));
		SqlParameterSource[] batch = IntStream.range(0, trackIds.size())
			.mapToObj(i -> new MapSqlParameterSource()
				.addValue("userId", userId).addValue("trackId", trackIds.get(i))
				.addValue("position", i + 1).addValue("source", sources.get(i)))
			.toArray(SqlParameterSource[]::new);
		jdbc.batchUpdate("""
				INSERT INTO user_favorite_tracks (user_id, track_id, position, source)
				VALUES (:userId, :trackId, :position, :source)
				""", batch);
	}

	public void updateNickname(Long userId, String nickname) {
		jdbc.update("UPDATE users SET nickname = :nickname, updated_at = now() WHERE id = :userId",
			Map.of("nickname", nickname, "userId", userId));
	}

	public void markOnboarded(Long userId) {
		jdbc.update("UPDATE users SET onboarded_at = now(), updated_at = now() WHERE id = :userId",
			Map.of("userId", userId));
	}

	public boolean isNicknameTakenByOther(Long userId, String nickname) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"SELECT EXISTS (SELECT 1 FROM users WHERE nickname = :nickname AND id <> :userId)",
			Map.of("nickname", nickname, "userId", userId), Boolean.class));
	}

	public Long findGenreIdBySlug(String slug) {
		return jdbc.query("SELECT id FROM genres WHERE slug = :slug", Map.of("slug", slug), (rs, n) -> rs.getLong("id"))
			.stream().findFirst().orElse(null);
	}
}
