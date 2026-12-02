package org.example.sogone.rating.dto;

import java.util.List;
import java.util.Map;

/**
 * 사용자 평가 목록: 페이지 응답 + 별점별 개수 (필터 칩에 표시, 별점 필터와 상관없이 전체 기준)
 *
 * @param scoreCounts "1" ~ "10" → 개수 (없는 별점도 0으로 채움)
 */
public record UserRatingsPage(
	List<UserRatingItem> content,
	int page,
	int size,
	long totalElements,
	boolean hasNext,
	Map<String, Integer> scoreCounts
) {
}
