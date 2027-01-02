package org.example.sogone.recommendation.repository;

import java.sql.Types;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.recommendation.dto.HomeSection;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 홈 화면 조회와 노출·반응·피드백·오늘의 추천 저장 */
@Repository
@RequiredArgsConstructor
public class RecommendationRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/* ---------- 사용자 ---------- */

	public record HomeUser(String nickname, boolean onboarded, int ratingCount) {
	}

	public Optional<HomeUser> findUser(Long userId) {
		return jdbc.query("""
				SELECT u.nickname, u.onboarded_at IS NOT NULL AS onboarded, COALESCE(s.rating_count, 0) AS rating_count
				FROM users u LEFT JOIN user_stats s ON s.user_id = u.id
				WHERE u.id = :userId AND u.status <> 'DELETED' AND u.deleted_at IS NULL
				""", Map.of("userId", userId),
			(rs, n) -> new HomeUser(rs.getString("nickname"), rs.getBoolean("onboarded"), rs.getInt("rating_count")))
			.stream().findFirst();
	}

	/** 온보딩 완료 이벤트가 아직 처리되지 않았으면 (첫 후보 계산 전) true */
	public boolean isPreparing(Long userId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM outbox_events
				               WHERE aggregate_type = 'USER' AND aggregate_id = :userId
				                 AND event_type = 'OnboardingCompleted' AND published_at IS NULL AND failed_at IS NULL)
				""", Map.of("userId", userId.toString()), Boolean.class));
	}

	/* ---------- 곡 정보 ---------- */

	public record TrackInfo(TrackCard.Track track, RatingSummary rating, Integer myScore, boolean inWishlist) {
	}

	public Map<Long, TrackInfo> findTrackInfos(Long userId, Collection<Long> trackIds) {
		Map<Long, TrackInfo> result = new HashMap<>();
		if (trackIds.isEmpty()) {
			return result;
		}
		jdbc.query("""
				SELECT t.id, t.apple_id, t.title, t.artist_display_name, t.preview_url, t.available,
				       a.title AS album_title, a.artwork_url,
				       COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.rating_sum, 0) AS rating_sum,
				       r.score AS my_score, w.user_id IS NOT NULL AS in_wishlist
				FROM tracks t
				JOIN albums a ON a.id = t.album_id
				LEFT JOIN track_stats s ON s.track_id = t.id
				LEFT JOIN track_ratings r ON r.track_id = t.id AND r.user_id = :userId
				LEFT JOIN wishlist_items w ON w.track_id = t.id AND w.user_id = :userId
				WHERE t.id IN (:ids)
				""", Map.of("userId", userId, "ids", trackIds), rs -> {
			result.put(rs.getLong("id"), new TrackInfo(
				new TrackCard.Track(rs.getString("apple_id"), rs.getString("title"), rs.getString("artist_display_name"),
					rs.getString("album_title"), rs.getString("artwork_url"),
					rs.getBoolean("available") ? rs.getString("preview_url") : null),
				RatingSummary.of(rs.getInt("rating_count"), rs.getLong("rating_sum")),
				(Integer)rs.getObject("my_score"), rs.getBoolean("in_wishlist")));
		});
		return result;
	}

	public Optional<HomeSection.BaseTrack> findBaseTrack(Long trackId) {
		return jdbc.query("SELECT apple_id, title FROM tracks WHERE id = :id", Map.of("id", trackId),
			(rs, n) -> new HomeSection.BaseTrack(rs.getString("apple_id"), rs.getString("title"))).stream().findFirst();
	}

	public Optional<Integer> findMyScore(Long userId, Long trackId) {
		return jdbc.queryForList("SELECT score FROM track_ratings WHERE user_id = :userId AND track_id = :trackId",
			Map.of("userId", userId, "trackId", trackId), Integer.class).stream().findFirst();
	}

	public record GenreInfo(Long id, String slug, String name) {
	}

	public Optional<GenreInfo> findGenre(Long genreId) {
		return jdbc.query("SELECT id, slug, name FROM genres WHERE id = :id", Map.of("id", genreId),
			(rs, n) -> new GenreInfo(rs.getLong("id"), rs.getString("slug"), rs.getString("name"))).stream().findFirst();
	}

	public Map<Long, String> findGenreNames(Collection<Long> genreIds) {
		Map<Long, String> names = new HashMap<>();
		if (!genreIds.isEmpty()) {
			jdbc.query("SELECT id, name FROM genres WHERE id IN (:ids)", Map.of("ids", genreIds),
				rs -> {
					names.put(rs.getLong("id"), rs.getString("name"));
				});
		}
		return names;
	}

	/* ---------- 노출·반응 ---------- */

	public Long insertImpression(Long userId, Long trackId, String section, int position, Long batchId,
		String algorithm) {
		return jdbc.queryForObject("""
				INSERT INTO recommendation_impressions (user_id, track_id, section, position, batch_id, algorithm)
				VALUES (:userId, :trackId, :section, :position, :batchId, :algorithm) RETURNING id
				""", new MapSqlParameterSource("userId", userId).addValue("trackId", trackId)
				.addValue("section", section).addValue("position", position)
				.addValue("batchId", batchId, Types.BIGINT).addValue("algorithm", algorithm),
			Long.class);
	}

	/** @return 내 노출이면 true */
	public boolean setAction(Long userId, Long impressionId, String action) {
		return jdbc.update("""
				UPDATE recommendation_impressions SET action = :action, action_at = now()
				WHERE id = :id AND user_id = :userId
				""", Map.of("id", impressionId, "userId", userId, "action", action)) > 0;
	}

	/* ---------- 피드백 ---------- */

	public void upsertFeedback(Long userId, Long trackId, String type) {
		jdbc.update("""
				INSERT INTO rec_feedback (user_id, track_id, type) VALUES (:userId, :trackId, :type)
				ON CONFLICT (user_id, track_id) DO UPDATE SET type = EXCLUDED.type, created_at = now()
				""", Map.of("userId", userId, "trackId", trackId, "type", type));
	}

	public void deleteFeedback(Long userId, String appleId) {
		jdbc.update("""
				DELETE FROM rec_feedback f USING tracks t
				WHERE f.track_id = t.id AND t.apple_id = :appleId AND f.user_id = :userId
				""", Map.of("userId", userId, "appleId", appleId));
	}

	/* ---------- 오늘의 추천 ---------- */

	public record DailyPick(int position, Long trackId, String reasonText) {
	}

	public List<DailyPick> findDailyPicks(Long userId, LocalDate date) {
		return jdbc.query("""
				SELECT position, track_id, reason_text FROM daily_picks
				WHERE user_id = :userId AND pick_date = :date ORDER BY position
				""", Map.of("userId", userId, "date", date),
			(rs, n) -> new DailyPick(rs.getInt("position"), rs.getLong("track_id"), rs.getString("reason_text")));
	}

	/** 정해진 뒤에 평가(리뷰)했거나 인생곡에 넣은 곡과 반주 버전을 뺀다. @return 뺀 곡 수 */
	public int deleteKnownDailyPicks(Long userId, LocalDate date) {
		return jdbc.update("""
				DELETE FROM daily_picks d
				WHERE d.user_id = :userId AND d.pick_date = :date
				  AND (EXISTS (SELECT 1 FROM track_ratings r WHERE r.user_id = d.user_id AND r.track_id = d.track_id)
				    OR EXISTS (SELECT 1 FROM user_favorite_tracks f WHERE f.user_id = d.user_id AND f.track_id = d.track_id)
				    OR EXISTS (SELECT 1 FROM tracks t WHERE t.id = d.track_id AND t.instrumental))
				""", Map.of("userId", userId, "date", date));
	}

	/** 같은 날짜가 이미 있으면 그대로 둔다 (동시에 만들어도 하나만) */
	public void insertDailyPick(Long userId, LocalDate date, DailyPick pick) {
		jdbc.update("""
				INSERT INTO daily_picks (user_id, pick_date, position, track_id, reason_text)
				VALUES (:userId, :date, :position, :trackId, :reasonText)
				ON CONFLICT DO NOTHING
				""", new MapSqlParameterSource("userId", userId).addValue("date", date)
			.addValue("position", pick.position()).addValue("trackId", pick.trackId())
			.addValue("reasonText", pick.reasonText()));
	}

	public List<Long> findUsersWithCandidates() {
		return jdbc.queryForList("SELECT DISTINCT user_id FROM recommendation_candidates ORDER BY user_id", Map.of(),
			Long.class);
	}
}
