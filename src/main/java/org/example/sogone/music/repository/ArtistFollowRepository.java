package org.example.sogone.music.repository;

import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 아티스트 팔로우 (artist_follows) + 팔로워 수 (artist_stats.follower_count).
 * 팔로우 행이 실제로 생기거나 지워졌을 때만 팔로워 수를 바꿔, 같은 요청이 반복돼도 수가 두 번 바뀌지 않는다
 */
@Repository
@RequiredArgsConstructor
public class ArtistFollowRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/** @return 새로 팔로우했으면 true, 이미 팔로우 중이면 false */
	public boolean follow(Long userId, Long artistId, String source) {
		int inserted = jdbc.update("""
				INSERT INTO artist_follows (user_id, artist_id, source)
				VALUES (:userId, :artistId, :source)
				ON CONFLICT (user_id, artist_id) DO NOTHING
				""",
			Map.of("userId", userId, "artistId", artistId, "source", source));
		return inserted == 1;
	}

	/** @return 팔로우를 취소했으면 true, 원래 팔로우하지 않았으면 false */
	public boolean unfollow(Long userId, Long artistId) {
		int deleted = jdbc.update("""
				DELETE FROM artist_follows WHERE user_id = :userId AND artist_id = :artistId
				""",
			Map.of("userId", userId, "artistId", artistId));
		return deleted == 1;
	}

	/** 팔로워 수 +1 (통계 행이 없으면 1로 만든다) */
	public void incrementFollowerCount(Long artistId) {
		jdbc.update("""
				INSERT INTO artist_stats (artist_id, follower_count)
				VALUES (:artistId, 1)
				ON CONFLICT (artist_id) DO UPDATE SET
					follower_count = artist_stats.follower_count + 1,
					updated_at     = now()
				""",
			Map.of("artistId", artistId));
	}

	/** 팔로워 수 -1 (0 아래로 내려가지 않게) */
	public void decrementFollowerCount(Long artistId) {
		jdbc.update("""
				UPDATE artist_stats
				SET follower_count = GREATEST(follower_count - 1, 0),
				    updated_at     = now()
				WHERE artist_id = :artistId
				""",
			Map.of("artistId", artistId));
	}
}
