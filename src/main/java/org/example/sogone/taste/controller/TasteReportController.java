package org.example.sogone.taste.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.taste.dto.TasteReportResponse;
import org.example.sogone.taste.service.TasteReportService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class TasteReportController {
	private final TasteReportService tasteReportService;

	@GetMapping("/api/me/taste-report")
	public ResponseEntity<ApiResponse<TasteReportResponse>> report(@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(tasteReportService.report(userId)));
	}
}
