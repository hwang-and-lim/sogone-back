package org.example.sogone.chart.dto;

import java.time.LocalDate;
import java.util.List;

import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;

/** 주간 차트: 이번 주(월요일 시작) 평가 수 순 */
public record WeeklyChartResponse(LocalDate weekStart, List<Item> items) {
	/** @param rating 전체 기간 별점 */
	public record Item(int rank, TrackCard.Track track, int weeklyRatingCount, RatingSummary rating) {
	}
}
