package org.example.sogone.music.repository;

import java.util.List;
import java.util.Map;

import org.example.sogone.music.dto.ArtistCard;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 비슷한 아티스트 조회 (similar_artists). Apple 장애 시 DB 정보로 응답할 때 쓴다 */
@Repository
@RequiredArgsConstructor
public class SimilarArtistRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** 출처와 상관없이 점수 높은 순 (같은 아티스트가 여러 출처에 있으면 가장 높은 점수 하나만) */
	public List<ArtistCard> findSimilarArtists(Long artistId, int limit) {
		return jdbc.query("""
				SELECT a.apple_id, a.name, a.artwork_url
				FROM (
					SELECT similar_artist_id, MAX(similarity) AS similarity
					FROM similar_artists
					WHERE artist_id = :artistId
					GROUP BY similar_artist_id
				) s
				JOIN artists a ON a.id = s.similar_artist_id
				ORDER BY s.similarity DESC, a.id
				LIMIT :limit
				""",
			Map.of("artistId", artistId, "limit", limit),
			(rs, rowNum) -> new ArtistCard(rs.getString("apple_id"), rs.getString("name"), rs.getString("artwork_url")));
	}
}
