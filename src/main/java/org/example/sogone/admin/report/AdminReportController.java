package org.example.sogone.admin.report;

import org.example.sogone.admin.report.AdminReportDtos.ReportDetail;
import org.example.sogone.admin.report.AdminReportDtos.ReportGroup;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.report.dto.ReportTargetType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 운영자 신고 관리 (ADMIN 전용, SecurityConfig의 /api/admin/**) */
@RestController
@RequestMapping("/api/admin/reports")
@RequiredArgsConstructor
public class AdminReportController {
	private final AdminReportService adminReportService;

	@GetMapping
	public ResponseEntity<ApiResponse<PageResponse<ReportGroup>>> list(
		@RequestParam(defaultValue = "PENDING") String status,
		@RequestParam(required = false) ReportTargetType targetType,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
		return ResponseEntity.ok(ApiResponse.ok(adminReportService.list(status, targetType, page, size)));
	}

	@GetMapping("/targets/{targetType}/{targetId}")
	public ResponseEntity<ApiResponse<ReportDetail>> detail(
		@PathVariable ReportTargetType targetType, @PathVariable Long targetId) {
		return ResponseEntity.ok(ApiResponse.ok(adminReportService.detail(targetType, targetId)));
	}

	@PostMapping("/targets/{targetType}/{targetId}/resolve")
	public ResponseEntity<ApiResponse<ResolveResponse>> resolve(
		@AuthenticationPrincipal Long adminId,
		@PathVariable ReportTargetType targetType, @PathVariable Long targetId,
		@Valid @RequestBody ResolveRequest request) {
		return ResponseEntity.ok(ApiResponse.ok(adminReportService.resolve(adminId, targetType, targetId, request)));
	}
}
