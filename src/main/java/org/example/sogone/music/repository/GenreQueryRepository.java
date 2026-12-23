package org.example.sogone.music.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.music.dto.genre.GenreDetailResponse.TagSummary;
import org.example.sogone.music.dto.genre.GenreTrackItem;
import org.example.sogone.music.dto.genre.GenreTrackSort;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/**
 * 장르 화면용 조회 (JDBC). 정렬·집계가 많아 SQL로 직접 쓴다.
 * 장르의 곡은 "평가가 있는 곡"만 (API 문서: DB에 저장된 곡 = 평가가 있는 곡)
 */
@Repository
@RequiredArgsConstructor
public class GenreQueryRepository {
	private static final int TOP_TAG_LIMIT = 8;
	private static final int TOP_RATED_MIN_COUNT = 10;

	private final NamedParameterJdbcTemplate jdbc;

	/** 이 장르에서 많이 쓰인 태그 (공식이고, 다른 태그에 묶이지 않은 대표 태그, 활성 상태만) */
	public List<TagSummary> findTopTags(Long genreId) {
		return jdbc.query("""
				SELECT t.id, t.name
				FROM tag_stats s
				JOIN tags t ON t.id = s.tag_id
				WHERE s.genre_id = :genreId
				  AND t.is_official = true
				  AND t.canonical_tag_id IS NULL
				  AND t.status = 'ACTIVE'
				ORDER BY s.use_count DESC, t.id
				LIMIT :limit
				""",
			Map.of("genreId", genreId, "limit", TOP_TAG_LIMIT),
			(rs, rowNum) -> new TagSummary(rs.getLong("id"), rs.getString("name")));
	}

	public boolean isFavoriteGenre(Long userId, Long genreId) {
		if (userId == null) {
			return false;
		}
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM user_favorite_genres WHERE user_id = :userId AND genre_id = :genreId)
				""",
			Map.of("userId", userId, "genreId", genreId), Boolean.class));
	}

	/**
	 * 장르(+하위 장르)의 곡 한 페이지.
	 * 한 곡이 상위·하위 장르에 모두 달려 있어도 한 번만 나오도록 장르 조건은 EXISTS로 건다
	 */
	public List<GenreTrackItem> findTracks(Collection<Long> genreIds, GenreTrackSort sort, int page, int size) {
		String sql = """
			SELECT t.apple_id, t.title, t.artist_display_name, t.preview_url, t.available,
			       a.title AS album_title, a.artwork_url,
			       s.rating_count, s.rating_sum
			""" + from(sort) + orderBy(sort) + """
			LIMIT :limit OFFSET :offset
			""";
		MapSqlParameterSource params = params(genreIds)
			.addValue("limit", size)
			.addValue("offset", (long)page * size);

		return jdbc.query(sql, params, (rs, rowNum) -> new GenreTrackItem(
			new TrackCard.Track(
				rs.getString("apple_id"),
				rs.getString("title"),
				rs.getString("artist_display_name"),
				rs.getString("album_title"),
				rs.getString("artwork_url"),
				rs.getBoolean("available") ? rs.getString("preview_url") : null),
			RatingSummary.of(rs.getInt("rating_count"), rs.getLong("rating_sum"))));
	}

	public long countTracks(Collection<Long> genreIds, GenreTrackSort sort) {
		Long count = jdbc.queryForObject("SELECT count(*) " + from(sort), params(genreIds), Long.class);
		return count == null ? 0 : count;
	}

	private MapSqlParameterSource params(Collection<Long> genreIds) {
		return new MapSqlParameterSource()
			.addValue("genreIds", genreIds)
			.addValue("minCount", TOP_RATED_MIN_COUNT);
	}

	// 공통 조건: 장르 소속 + 평가가 있는 곡. TOP_RATED는 평가 10개 이상
	private String from(GenreTrackSort sort) {
		String weekly = sort == GenreTrackSort.POPULAR ? """
			LEFT JOIN track_weekly_stats w
			       ON w.track_id = t.id AND w.week_start = date_trunc('week', now())::date
			""" : "";
		String minCount = sort == GenreTrackSort.TOP_RATED ? "AND s.rating_count >= :minCount\n" : "";
		return """
			FROM tracks t
			JOIN albums a ON a.id = t.album_id
			JOIN track_stats s ON s.track_id = t.id
			""" + weekly + """
			WHERE s.rating_count > 0
			  AND EXISTS (SELECT 1 FROM track_genres tg WHERE tg.track_id = t.id AND tg.genre_id IN (:genreIds))
			""" + minCount;
	}

	// 같은 값이면 평가 수 → id로 순서를 고정해 페이지가 겹치거나 빠지지 않게 한다
	private String orderBy(GenreTrackSort sort) {
		return switch (sort) {
			case POPULAR -> "ORDER BY COALESCE(w.rating_count, 0) DESC, s.rating_count DESC, t.id DESC\n";
			case TOP_RATED -> "ORDER BY s.rating_sum::numeric / s.rating_count DESC, s.rating_count DESC, t.id DESC\n";
			case LATEST -> "ORDER BY t.release_date DESC NULLS LAST, t.id DESC\n";
		};
	}
}
