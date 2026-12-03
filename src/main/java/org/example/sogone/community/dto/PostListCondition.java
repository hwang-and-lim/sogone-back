package org.example.sogone.community.dto;

import java.util.List;

/**
 * 글 목록 조건 (서비스에서 slug·태그 이름을 id로 바꾼 뒤).
 *
 * @param genreIds null이면 장르 조건 없음
 * @param tagId    대표 태그 id (묶인 태그는 대표 태그로 바꿔 둠). null이면 조건 없음
 * @param decade   연대 시작 연도. null이면 조건 없음
 */
public record PostListCondition(
	PostType type,
	List<Long> genreIds,
	Long tagId,
	Integer decade,
	PostSort sort,
	PostPeriod period
) {
}
