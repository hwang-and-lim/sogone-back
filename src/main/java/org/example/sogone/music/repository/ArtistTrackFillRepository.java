package org.example.sogone.music.repository;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 인기곡을 미리 저장할 아티스트·곡 조회 */
@Repository
@RequiredArgsConstructor
public class ArtistTrackFillRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** @param followed 팔로우한 사용자가 있는지 (없으면 온보딩 목록에만 있는 아티스트) */
	public record Target(String appleId, boolean followed) {
	}

	/** 활성 온보딩 아티스트 + 누군가 팔로우한 아티스트. 팔로우한 아티스트가 먼저 */
	public List<Target> findTargets() {
		return jdbc.query("""
				SELECT a.apple_id, EXISTS (SELECT 1 FROM artist_follows f WHERE f.artist_id = a.id) AS followed
				FROM artists a
				WHERE a.apple_id IS NOT NULL
				  AND (EXISTS (SELECT 1 FROM artist_follows f WHERE f.artist_id = a.id)
				    OR EXISTS (SELECT 1 FROM onboarding_artists o WHERE o.artist_id = a.id AND o.is_active))
				ORDER BY followed DESC, a.id
				""", Map.of(), (rs, n) -> new Target(rs.getString("apple_id"), rs.getBoolean("followed")));
	}

	/** 이 중 이미 저장된 곡의 Apple ID */
	public Set<String> findSavedTrackIds(Collection<String> appleIds) {
		return appleIds.isEmpty() ? Set.of() : new HashSet<>(jdbc.queryForList(
			"SELECT apple_id FROM tracks WHERE apple_id IN (:ids)", Map.of("ids", appleIds), String.class));
	}
}
