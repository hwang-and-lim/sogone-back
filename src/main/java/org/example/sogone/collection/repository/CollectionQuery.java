package org.example.sogone.collection.repository;

import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.collection.dto.CollectionCard;
import org.example.sogone.collection.dto.CollectionDetail;
import org.example.sogone.collection.dto.CollectionItem;
import org.example.sogone.collection.dto.CollectionSort;
import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.user.dto.UserSummary;
import org.example.sogone.user.repository.BlockedUsers;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 컬렉션 카드·상세 조회 (API 문서 10-1, 10-3). 카드는 id 묶음으로 한 번에 조립한다 */
@Repository
@RequiredArgsConstructor
public class CollectionQuery {
	public static final int MIN_ITEMS_FOR_EXPLORE = 3;
	private static final int COVER_COUNT = 4;

	private final NamedParameterJdbcTemplate jdbc;

	/* ========================= 목록 ========================= */

	/** 탐색: 공개 + 3곡 이상, 차단 관계 제외 */
	public List<Long> findExploreIds(CollectionSort sort, Long viewerId, int page, int size) {
		String order = sort == CollectionSort.POPULAR
			? " ORDER BY c.like_count DESC, c.item_count DESC, c.updated_at DESC, c.id DESC"
			: " ORDER BY c.updated_at DESC, c.id DESC";
		return jdbc.queryForList("SELECT c.id FROM collections c " + EXPLORE + order + " LIMIT :size OFFSET :offset",
			viewer(viewerId).addValue("size", size).addValue("offset", (long)page * size), Long.class);
	}

	public long countExplore(Long viewerId) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM collections c " + EXPLORE, viewer(viewerId), Long.class);
		return count == null ? 0 : count;
	}

	private static final String EXPLORE = """
		WHERE c.deleted_at IS NULL AND c.is_public AND c.status = 'NORMAL' AND c.item_count >= %d
		""".formatted(MIN_ITEMS_FOR_EXPLORE) + BlockedUsers.excludeFor("c.user_id");

	/** 사용자의 컬렉션: 본인이면 비공개 포함, 남이면 공개만 (차단 관계면 비어 있음) */
	public List<Long> findUserIds(Long userId, Long viewerId, int page, int size) {
		return jdbc.queryForList("SELECT c.id FROM collections c " + USER
				+ " ORDER BY c.updated_at DESC, c.id DESC LIMIT :size OFFSET :offset",
			viewer(viewerId).addValue("userId", userId).addValue("size", size).addValue("offset", (long)page * size),
			Long.class);
	}

	public long countUser(Long userId, Long viewerId) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM collections c " + USER,
			viewer(viewerId).addValue("userId", userId), Long.class);
		return count == null ? 0 : count;
	}

	private static final String USER = """
		WHERE c.user_id = :userId AND c.deleted_at IS NULL
		  AND ((c.is_public AND c.status = 'NORMAL') OR (c.user_id = :viewerId AND c.status <> 'REMOVED'))
		""" + BlockedUsers.excludeFor("c.user_id");

	/** 내 컬렉션 전부 (비공개 포함, 최근 수정순) */
	public List<Long> findMineIds(Long userId) {
		return jdbc.queryForList("""
				SELECT id FROM collections WHERE user_id = :userId AND deleted_at IS NULL AND status <> 'REMOVED'
				ORDER BY updated_at DESC, id DESC
				""", Map.of("userId", userId), Long.class);
	}

	/**
	 * 컬렉션 카드 (ids 순서 그대로).
	 * @param containsTrack null이 아니면 카드마다 이 곡이 담겼는지 붙인다
	 */
	public List<CollectionCard> cards(List<Long> ids, String containsTrack) {
		if (ids.isEmpty()) {
			return List.of();
		}
		Map<Long, List<String>> covers = new HashMap<>();
		jdbc.query("""
				SELECT x.collection_id, x.artwork_url FROM (
					SELECT ci.collection_id, a.artwork_url, ci.position,
					       row_number() OVER (PARTITION BY ci.collection_id ORDER BY ci.position) AS rn
					FROM collection_items ci
					JOIN tracks t ON t.id = ci.track_id
					JOIN albums a ON a.id = t.album_id
					WHERE ci.collection_id IN (:ids)) x
				WHERE x.rn <= :covers
				ORDER BY x.collection_id, x.position
				""", Map.of("ids", ids, "covers", COVER_COUNT), (RowCallbackHandler)rs -> covers
			.computeIfAbsent(rs.getLong("collection_id"), k -> new ArrayList<>()).add(rs.getString("artwork_url")));

		Map<Long, CollectionCard> byId = new HashMap<>();
		jdbc.query("""
				SELECT c.id, c.title, c.description, c.is_public, c.item_count, c.like_count, c.updated_at,
				       u.id AS user_id, u.nickname, u.profile_image_url,
				       CASE WHEN CAST(:track AS TEXT) IS NULL THEN NULL ELSE EXISTS (
				           SELECT 1 FROM collection_items ci JOIN tracks t ON t.id = ci.track_id
				           WHERE ci.collection_id = c.id AND t.apple_id = :track) END AS contains_track
				FROM collections c JOIN users u ON u.id = c.user_id
				WHERE c.id IN (:ids)
				""", new MapSqlParameterSource().addValue("ids", ids).addValue("track", containsTrack, Types.VARCHAR),
			(RowCallbackHandler)rs -> byId.put(rs.getLong("id"), new CollectionCard(rs.getLong("id"),
				rs.getString("title"), rs.getString("description"), rs.getBoolean("is_public"), rs.getInt("item_count"),
				rs.getInt("like_count"), covers.getOrDefault(rs.getLong("id"), List.of()),
				new UserSummary(rs.getLong("user_id"), rs.getString("nickname"), rs.getString("profile_image_url")),
				rs.getTimestamp("updated_at").toInstant(), (Boolean)rs.getObject("contains_track"))));
		return ids.stream().filter(byId::containsKey).map(byId::get).toList();
	}

	/* ========================= 상세 ========================= */

	/** 상세 (노출 여부는 호출하는 쪽에서 먼저 판단). 곡 별점·내 별점은 쿼리 한 번에 함께 가져온다 */
	public Optional<CollectionDetail> detail(Long id, Long viewerId) {
		List<CollectionItem> items = jdbc.query("""
				SELECT ci.position, ci.created_at, t.apple_id, t.title, t.artist_display_name, t.preview_url, t.available,
				       a.title AS album_title, a.artwork_url,
				       COALESCE(s.rating_count, 0) AS rating_count, COALESCE(s.rating_sum, 0) AS rating_sum, r.score
				FROM collection_items ci
				JOIN tracks t ON t.id = ci.track_id
				JOIN albums a ON a.id = t.album_id
				LEFT JOIN track_stats s ON s.track_id = t.id
				LEFT JOIN track_ratings r ON r.track_id = t.id AND r.user_id = :viewerId
				WHERE ci.collection_id = :id
				ORDER BY ci.position
				""", viewer(viewerId).addValue("id", id), (rs, n) -> new CollectionItem(rs.getInt("position"),
				new TrackCard.Track(rs.getString("apple_id"), rs.getString("title"), rs.getString("artist_display_name"),
					rs.getString("album_title"), rs.getString("artwork_url"),
					rs.getBoolean("available") ? rs.getString("preview_url") : null),
				RatingSummary.of(rs.getInt("rating_count"), rs.getLong("rating_sum")),
				(Integer)rs.getObject("score"), rs.getTimestamp("created_at").toInstant()));

		return jdbc.query("""
				SELECT c.id, c.title, c.description, c.is_public, c.item_count, c.created_at, c.updated_at,
				       u.id AS user_id, u.nickname, u.profile_image_url
				FROM collections c JOIN users u ON u.id = c.user_id
				WHERE c.id = :id
				""", Map.of("id", id), (rs, n) -> new CollectionDetail(rs.getLong("id"), rs.getString("title"),
				rs.getString("description"), rs.getBoolean("is_public"), rs.getInt("item_count"),
				new UserSummary(rs.getLong("user_id"), rs.getString("nickname"), rs.getString("profile_image_url")),
				rs.getLong("user_id") == (viewerId == null ? -1L : viewerId), items,
				rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant()))
			.stream().findFirst();
	}

	private MapSqlParameterSource viewer(Long viewerId) {
		return new MapSqlParameterSource().addValue("viewerId", viewerId, Types.BIGINT);
	}
}
