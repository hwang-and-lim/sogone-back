package org.example.sogone.chart.service;

import org.example.sogone.chart.dto.NewReleaseResponse;
import org.example.sogone.chart.dto.WeeklyChartResponse;
import org.example.sogone.chart.repository.ChartQuery;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChartService {
	static final int MAX_SIZE = 100;

	private final ChartQuery chartQuery;

	public WeeklyChartResponse weekly(Long genreId, int size) {
		return new WeeklyChartResponse(chartQuery.currentWeekStart(), chartQuery.weekly(genreId, checked(size)));
	}

	public NewReleaseResponse newReleases(Long genreId, int size) {
		return new NewReleaseResponse(chartQuery.newReleases(genreId, checked(size)));
	}

	private static int checked(int size) {
		if (size < 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return Math.min(size, MAX_SIZE);
	}
}
