package org.example.sogone.report.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.report.dto.ReportRequest;
import org.example.sogone.report.dto.ReportResponse;
import org.example.sogone.report.dto.TrackErrorReportRequest;
import org.example.sogone.report.service.ReportService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class ReportController {
	private final ReportService reportService;

	@PostMapping("/api/reports")
	public ResponseEntity<ApiResponse<ReportResponse>> report(
		@AuthenticationPrincipal Long userId, @Valid @RequestBody ReportRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(reportService.report(userId, request)));
	}

	@PostMapping("/api/tracks/{appleId}/error-reports")
	public ResponseEntity<ApiResponse<ReportResponse>> reportTrackError(
		@AuthenticationPrincipal Long userId, @PathVariable String appleId,
		@Valid @RequestBody TrackErrorReportRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(ApiResponse.ok(reportService.reportTrackError(userId, appleId, request)));
	}
}
