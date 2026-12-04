package org.example.sogone.collection.repository;

import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 컬렉션 만들기·수정·삭제와 곡 담기·빼기·순서 (collections, collection_items) */
@Repository
@RequiredArgsConstructor
public class CollectionRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public Long insert(Long userId, String title, String description, boolean isPublic) {
		return jdbc.queryForObject("""
				INSERT INTO collections (user_id, title, description, is_public)
				VALUES (:userId, :title, :description, :isPublic) RETURNING id
				""",
			new MapSqlParameterSource().addValue("userId", userId).addValue("title", title)
				.addValue("description", description, Types.VARCHAR).addValue("isPublic", isPublic),
			Long.class);
	}

	/** 수정. null인 값은 그대로 둔다 */
	public void update(Long id, String title, String description, Boolean isPublic) {
		jdbc.update("""
				UPDATE collections SET
					title       = COALESCE(:title, title),
					description = COALESCE(:description, description),
					is_public   = COALESCE(:isPublic, is_public),
					updated_at  = now()
				WHERE id = :id
				""",
			new MapSqlParameterSource().addValue("id", id).addValue("title", title, Types.VARCHAR)
				.addValue("description", description, Types.VARCHAR).addValue("isPublic", isPublic, Types.BOOLEAN));
	}

	public void softDelete(Long id) {
		jdbc.update("UPDATE collections SET deleted_at = now() WHERE id = :id AND deleted_at IS NULL", Map.of("id", id));
	}

	public Optional<CollectionState> findState(Long id, boolean forUpdate) {
		return jdbc.query("""
				SELECT user_id, is_public, deleted_at IS NOT NULL AS deleted, item_count, status = 'BLINDED' AS blinded
				FROM collections WHERE id = :id
				""" + (forUpdate ? " FOR UPDATE" : ""), Map.of("id", id),
			(rs, n) -> new CollectionState(rs.getLong("user_id"), rs.getBoolean("is_public"), rs.getBoolean("deleted"),
				rs.getInt("item_count"), rs.getBoolean("blinded"))).stream().findFirst();
	}

	public int countActive(Long userId) {
		Integer count = jdbc.queryForObject(
			"SELECT count(*) FROM collections WHERE user_id = :userId AND deleted_at IS NULL",
			Map.of("userId", userId), Integer.class);
		return count == null ? 0 : count;
	}

	public Optional<Long> findTrackId(String appleId) {
		return jdbc.queryForList("SELECT id FROM tracks WHERE apple_id = :appleId", Map.of("appleId", appleId), Long.class)
			.stream().findFirst();
	}

	/* ========================= 곡 ========================= */

	/** 맨 뒤에 담는다. @return 담았으면 true (이미 있으면 false) */
	public boolean addItem(Long id, Long trackId) {
		int inserted = jdbc.update("""
				INSERT INTO collection_items (collection_id, track_id, position)
				VALUES (:id, :trackId,
				        (SELECT COALESCE(max(position), 0) + 1 FROM collection_items WHERE collection_id = :id))
				ON CONFLICT DO NOTHING
				""", Map.of("id", id, "trackId", trackId));
		if (inserted == 1) {
			touch(id, 1);
		}
		return inserted == 1;
	}

	/** 빼고 뒤 곡들의 position을 하나씩 당긴다. @return 뺐으면 true */
	public boolean removeItem(Long id, Long trackId) {
		List<Integer> removed = jdbc.queryForList("""
				DELETE FROM collection_items WHERE collection_id = :id AND track_id = :trackId RETURNING position
				""", Map.of("id", id, "trackId", trackId), Integer.class);
		if (removed.isEmpty()) {
			return false;
		}
		jdbc.update("UPDATE collection_items SET position = position - 1 WHERE collection_id = :id AND position > :pos",
			Map.of("id", id, "pos", removed.getFirst()));
		touch(id, -1);
		return true;
	}

	/** 현재 곡의 Apple ID (순서대로) */
	public List<String> findItemAppleIds(Long id) {
		return jdbc.queryForList("""
				SELECT t.apple_id FROM collection_items ci JOIN tracks t ON t.id = ci.track_id
				WHERE ci.collection_id = :id ORDER BY ci.position
				""", Map.of("id", id), String.class);
	}

	/** appleIds 순서대로 position을 1부터 다시 매긴다 */
	public void reorder(Long id, List<String> appleIds) {
		SqlParameterSource[] batch = new SqlParameterSource[appleIds.size()];
		for (int i = 0; i < appleIds.size(); i++) {
			batch[i] = new MapSqlParameterSource().addValue("id", id).addValue("appleId", appleIds.get(i))
				.addValue("position", i + 1);
		}
		jdbc.batchUpdate("""
				UPDATE collection_items SET position = :position
				WHERE collection_id = :id AND track_id = (SELECT t.id FROM tracks t WHERE t.apple_id = :appleId)
				""", batch);
		touch(id, 0);
	}

	private void touch(Long id, int itemDiff) {
		jdbc.update("""
				UPDATE collections SET item_count = GREATEST(item_count + :diff, 0), updated_at = now() WHERE id = :id
				""", Map.of("id", id, "diff", itemDiff));
	}
}
