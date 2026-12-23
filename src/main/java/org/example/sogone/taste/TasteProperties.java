package org.example.sogone.taste;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 취향 배치 설정.
 *
 * @param batchCron          매일 새벽 전체 계산 (기본 04:00, "-"이면 끔)
 * @param cfEnabled          협업 필터링 계산 여부
 * @param cfMinTotalRatings  전체 평가가 이 수 이상 쌓여야 CF를 계산
 * @param cfMinCommonUsers   두 곡을 함께 높게 평가한 사람이 이 수 이상이어야 비슷한 곡으로 본다
 */
@ConfigurationProperties("taste")
public record TasteProperties(
	String batchCron,
	boolean cfEnabled,
	Integer cfMinTotalRatings,
	Integer cfMinCommonUsers
) {
	public int minTotalRatings() {
		return cfMinTotalRatings == null ? 1000 : cfMinTotalRatings;
	}

	public int minCommonUsers() {
		return cfMinCommonUsers == null ? 3 : cfMinCommonUsers;
	}
}
