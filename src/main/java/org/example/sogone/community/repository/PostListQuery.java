package org.example.sogone.community.repository;

import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.community.dto.PostListCondition;
import org.example.sogone.community.dto.PostSort;
import org.example.sogone.user.repository.BlockedUsers;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 글 목록의 글 id 고르기 (API 문서 12-1). 카드 조립은 PostCardQuery가 id 묶음으로 한다.
 * 정렬마다 마지막에 p.id를 붙여 같은 값끼리도 순서가 고정되게 한다 (페이지가 겹치거나 빠지지 않게)
 */
@Repository
@RequiredArgsConstructor
public class PostListQuery {
	private final NamedParameterJdbcTemplate jdbc;

	public List<Long> findIds(PostListCondition condition, Long viewerId, int page, int size) {
		MapSqlParameterSource params = params(condition, viewerId)
			.addValue("size", size).addValue("offset", (long)page * size);
		return jdbc.queryForList("SELECT p.id FROM posts p " + where(condition) + orderBy(condition.sort())
			+ " LIMIT :size OFFSET :offset", params, Long.class);
	}

	public long count(PostListCondition condition, Long viewerId) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM posts p " + where(condition),
			params(condition, viewerId), Long.class);
		return count == null ? 0 : count;
	}

	/** 장르 slug → 그 장르와 하위 장르 id (활성만). 없으면 empty */
	public Optional<List<Long>> findGenreWithChildren(String slug) {
		List<Long> ids = jdbc.queryForList("""
				SELECT c.id FROM genres g JOIN genres c ON (c.id = g.id OR c.parent_id = g.id) AND c.is_active
				WHERE g.slug = :slug AND g.is_active
				""", Map.of("slug", slug), Long.class);
		return ids.isEmpty() ? Optional.empty() : Optional.of(ids);
	}

	public List<Long> findFavoriteGenreIds(Long userId) {
		return jdbc.queryForList("SELECT genre_id FROM user_favorite_genres WHERE user_id = :userId",
			Map.of("userId", userId), Long.class);
	}

	/** 태그 이름 → 대표 태그 id (묶인 태그면 대표 태그). 없거나 숨긴 태그면 empty */
	public Optional<Long> findCanonicalTagId(String name) {
		return jdbc.queryForList("SELECT COALESCE(canonical_tag_id, id) FROM tags WHERE name = :name AND status = 'ACTIVE'",
			Map.of("name", name), Long.class).stream().findFirst();
	}

	private String where(PostListCondition c) {
		StringBuilder sql = new StringBuilder("WHERE p.status = 'NORMAL' AND p.deleted_at IS NULL ");
		if (c.type() != null) {
			sql.append("AND p.type = :type ");
		}
		if (c.genreIds() != null) {
			sql.append("AND p.genre_id IN (:genreIds) ");
		}
		if (c.tagId() != null) {
			sql.append("""
				AND EXISTS (SELECT 1 FROM post_tags pt JOIN tags t ON t.id = pt.tag_id
				            WHERE pt.post_id = p.id AND COALESCE(t.canonical_tag_id, t.id) = :tagId)
				""");
		}
		if (c.decade() != null) {
			sql.append("""
				AND EXISTS (SELECT 1 FROM post_tracks pt
				            LEFT JOIN tracks t ON t.id = pt.track_id
				            LEFT JOIN albums a ON a.id = pt.album_id
				            WHERE pt.post_id = p.id
				              AND COALESCE(t.release_date, a.release_date) >= :decadeFrom
				              AND COALESCE(t.release_date, a.release_date) < :decadeTo)
				""");
		}
		if (c.sort() == PostSort.HOT) {
			sql.append("AND p.created_at >= now() - CAST(:period AS interval) ");
		}
		return sql.append(BlockedUsers.excludeFor("p.user_id")).toString();
	}

	private String orderBy(PostSort sort) {
		return switch (sort) {
			case HOT -> " ORDER BY p.hot_score DESC, p.created_at DESC, p.id DESC";
			case LATEST -> " ORDER BY p.created_at DESC, p.id DESC";
			// 처음엔 "즐겨찾는 장르 글 먼저 + 최신순" (취향 프로필 #60 이후 개선)
			case TASTE -> """
				 ORDER BY EXISTS (SELECT 1 FROM user_favorite_genres f
				                  WHERE f.user_id = :viewerId AND f.genre_id = p.genre_id) DESC,
				          p.created_at DESC, p.id DESC""";
		};
	}

	private MapSqlParameterSource params(PostListCondition c, Long viewerId) {
		MapSqlParameterSource params = new MapSqlParameterSource()
			.addValue("viewerId", viewerId, Types.BIGINT)
			.addValue("type", c.type() == null ? null : c.type().name())
			.addValue("genreIds", c.genreIds())
			.addValue("tagId", c.tagId())
			.addValue("period", c.period().interval());
		if (c.decade() != null) {
			params.addValue("decadeFrom", LocalDate.of(c.decade(), 1, 1))
				.addValue("decadeTo", LocalDate.of(c.decade() + 10, 1, 1));
		}
		return params;
	}
}
