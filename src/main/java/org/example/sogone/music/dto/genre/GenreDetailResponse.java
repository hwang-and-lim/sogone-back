package org.example.sogone.music.dto.genre;

import java.util.List;

import org.example.sogone.music.dto.GenreSummary;

/**
 * 장르 상세 (화면 상단): GET /api/genres/{slug}
 *
 * @param parent     상위 장르. 최상위면 null
 * @param children   활성 하위 장르 (sort_order 순)
 * @param topTags    이 장르에서 많이 쓰인 태그 상위 8개 (공식·대표 태그만)
 * @param isFavorite 내 즐겨찾는 장르인지 (비로그인이면 false)
 */
public record GenreDetailResponse(
	Long id,
	String name,
	String slug,
	GenreSummary parent,
	List<GenreSummary> children,
	List<TagSummary> topTags,
	boolean isFavorite
) {
	public record TagSummary(Long id, String name) {
	}
}
