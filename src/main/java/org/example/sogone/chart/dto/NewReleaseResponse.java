package org.example.sogone.chart.dto;

import java.time.LocalDate;
import java.util.List;

import org.example.sogone.music.dto.RatingSummary;

/** 평점 높은 신보: 최근 90일 안에 나온 앨범, 평가 5개 이상, 평균 높은 순 */
public record NewReleaseResponse(List<Item> items) {
	public record Item(Album album, RatingSummary rating) {
	}

	public record Album(String appleId, String title, String artistName, LocalDate releaseDate, String artworkUrl) {
	}
}
