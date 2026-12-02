package org.example.sogone.global.common;

import java.util.List;

/**
 * 목록 API 공통 페이지 응답 (API 문서 0-4).
 * { content, page, size, totalElements, hasNext }
 */
public record PageResponse<T>(
	List<T> content,
	int page,
	int size,
	long totalElements,
	boolean hasNext
) {
	public static final int DEFAULT_SIZE = 20;
	public static final int MAX_SIZE = 50;

	public static <T> PageResponse<T> of(List<T> content, int page, int size, long totalElements) {
		return new PageResponse<>(content, page, size, totalElements, (long)(page + 1) * size < totalElements);
	}
}
