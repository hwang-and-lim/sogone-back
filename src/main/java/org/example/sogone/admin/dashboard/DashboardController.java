package org.example.sogone.admin.dashboard;

import java.time.LocalDate;
import java.util.List;

import org.example.sogone.admin.dashboard.DashboardDtos.AppleApiDaily;
import org.example.sogone.admin.dashboard.DashboardDtos.Dashboard;
import org.example.sogone.global.common.ApiResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 운영자 대시보드·시스템 (ADMIN 전용) */
@Tag(name = "15. 운영자")
@RestController
@RequiredArgsConstructor
public class DashboardController {
	private final DashboardService dashboardService;

	@Operation(summary = "대시보드")
	@GetMapping("/api/admin/dashboard")
	public ResponseEntity<ApiResponse<Dashboard>> dashboard() {
		return ResponseEntity.ok(ApiResponse.ok(dashboardService.dashboard()));
	}

	@Operation(summary = "Apple API 일별 통계")
	@GetMapping("/api/admin/system/apple-api")
	public ResponseEntity<ApiResponse<List<AppleApiDaily>>> appleApi(
		@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
		@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return ResponseEntity.ok(ApiResponse.ok(dashboardService.appleApi(from, to)));
	}
}
