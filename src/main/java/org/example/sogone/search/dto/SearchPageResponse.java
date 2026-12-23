package org.example.sogone.search.dto;

import java.util.List;

import org.example.sogone.global.common.PageResponse;

/** 종류별 검색: 페이지 응답 + partial (API 문서 5-2) */
public record SearchPageResponse<T>(
	List<T> content,
	int page,
	int size,
	long totalElements,
	boolean hasNext,
	boolean partial
) {
	public static <T> SearchPageResponse<T> of(PageResponse<T> page, boolean partial) {
		return new SearchPageResponse<>(page.content(), page.page(), page.size(), page.totalElements(), page.hasNext(),
			partial);
	}
}
