package org.example.sogone.chart.controller;

import org.example.sogone.chart.dto.NewReleaseResponse;
import org.example.sogone.chart.dto.WeeklyChartResponse;
import org.example.sogone.chart.service.ChartService;
import org.example.sogone.global.common.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 차트 (공개) */
@Tag(name = "5. 음악 정보")
@RestController
@RequestMapping("/api/charts")
@RequiredArgsConstructor
public class ChartController {
	private final ChartService chartService;

	@Operation(summary = "주간 차트")
	@GetMapping("/weekly")
	public ResponseEntity<ApiResponse<WeeklyChartResponse>> weekly(
		@RequestParam(required = false) Long genreId, @RequestParam(defaultValue = "20") int size) {
		return ResponseEntity.ok(ApiResponse.ok(chartService.weekly(genreId, size)));
	}

	@Operation(summary = "평점 높은 신보")
	@GetMapping("/new-releases")
	public ResponseEntity<ApiResponse<NewReleaseResponse>> newReleases(
		@RequestParam(required = false) Long genreId, @RequestParam(defaultValue = "20") int size) {
		return ResponseEntity.ok(ApiResponse.ok(chartService.newReleases(genreId, size)));
	}
}
