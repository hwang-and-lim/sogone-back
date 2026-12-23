package org.example.sogone.admin.audit;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "15. 운영자")
@RestController
@RequiredArgsConstructor
public class AuditLogController {
	private final AuditLogger auditLogger;

	@Operation(summary = "작업 기록")
	@GetMapping("/api/admin/audit-logs")
	@Transactional(readOnly = true)
	public ResponseEntity<ApiResponse<PageResponse<AuditLogItem>>> auditLogs(
		@RequestParam(required = false) Long adminId,
		@RequestParam(required = false) String targetType,
		@RequestParam(required = false) Long targetId,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
		if (page < 0 || size < 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return ResponseEntity.ok(ApiResponse.ok(
			auditLogger.find(adminId, targetType, targetId, page, Math.min(size, PageResponse.MAX_SIZE))));
	}
}
