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

import lombok.RequiredArgsConstructor;

/** 운영자 대시보드·시스템 (ADMIN 전용) */
@RestController
@RequiredArgsConstructor
public class DashboardController {
	private final DashboardService dashboardService;

	@GetMapping("/api/admin/dashboard")
	public ResponseEntity<ApiResponse<Dashboard>> dashboard() {
		return ResponseEntity.ok(ApiResponse.ok(dashboardService.dashboard()));
	}

	@GetMapping("/api/admin/system/apple-api")
	public ResponseEntity<ApiResponse<List<AppleApiDaily>>> appleApi(
		@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
		@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return ResponseEntity.ok(ApiResponse.ok(dashboardService.appleApi(from, to)));
	}
}
