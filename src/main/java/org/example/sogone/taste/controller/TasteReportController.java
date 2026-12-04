package org.example.sogone.taste.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.taste.dto.TasteReportResponse;
import org.example.sogone.taste.service.TasteReportService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "11. 취향 리포트")
@RestController
@RequiredArgsConstructor
public class TasteReportController {
	private final TasteReportService tasteReportService;

	@Operation(summary = "취향 리포트")
	@GetMapping("/api/me/taste-report")
	public ResponseEntity<ApiResponse<TasteReportResponse>> report(@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(tasteReportService.report(userId)));
	}
}
