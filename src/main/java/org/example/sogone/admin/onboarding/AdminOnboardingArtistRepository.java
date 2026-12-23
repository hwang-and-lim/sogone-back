package org.example.sogone.admin.onboarding;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.admin.onboarding.OnboardingArtistDtos.ArtistRow;
import org.example.sogone.admin.onboarding.OnboardingArtistDtos.GenreRef;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class AdminOnboardingArtistRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public Optional<GenreRef> findGenre(Long genreId) {
		return jdbc.query("SELECT id, name FROM genres WHERE id = :id", Map.of("id", genreId),
			(rs, n) -> new GenreRef(rs.getLong("id"), rs.getString("name"))).stream().findFirst();
	}

	/** 같은 장르 저장끼리 줄 세운다 */
	public Optional<GenreRef> lockGenre(Long genreId) {
		return jdbc.query("SELECT id, name FROM genres WHERE id = :id FOR UPDATE", Map.of("id", genreId),
			(rs, n) -> new GenreRef(rs.getLong("id"), rs.getString("name"))).stream().findFirst();
	}

	public List<ArtistRow> findArtists(Long genreId) {
		return jdbc.query("""
				WITH chosen AS (SELECT user_id FROM user_favorite_genres WHERE genre_id = :genreId)
				SELECT a.apple_id, a.name, o.sort_order, o.is_active,
				       CASE WHEN (SELECT count(*) FROM chosen) = 0 THEN 0
				            ELSE round((SELECT count(*) FROM artist_follows f
				                        WHERE f.artist_id = a.id AND f.source = 'ONBOARDING'
				                          AND f.user_id IN (SELECT user_id FROM chosen))::numeric
				                       / (SELECT count(*) FROM chosen), 3) END AS pick_rate
				FROM onboarding_artists o JOIN artists a ON a.id = o.artist_id
				WHERE o.genre_id = :genreId
				ORDER BY o.sort_order, a.id
				""", Map.of("genreId", genreId),
			(rs, n) -> new ArtistRow(rs.getString("apple_id"), rs.getString("name"), rs.getInt("sort_order"),
				rs.getBoolean("is_active"), rs.getDouble("pick_rate")));
	}

	public void replace(Long genreId, List<Long> artistIds, List<Boolean> active) {
		jdbc.update("DELETE FROM onboarding_artists WHERE genre_id = :genreId", Map.of("genreId", genreId));
		for (int i = 0; i < artistIds.size(); i++) {
			jdbc.update("""
					INSERT INTO onboarding_artists (genre_id, artist_id, sort_order, is_active)
					VALUES (:genreId, :artistId, :sortOrder, :active)
					""", Map.of("genreId", genreId, "artistId", artistIds.get(i), "sortOrder", i + 1,
				"active", active.get(i)));
		}
	}
}
