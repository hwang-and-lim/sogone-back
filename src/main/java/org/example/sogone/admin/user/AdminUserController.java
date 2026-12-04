package org.example.sogone.admin.user;

import org.example.sogone.admin.sanction.LiftRequest;
import org.example.sogone.admin.sanction.SanctionRequest;
import org.example.sogone.admin.sanction.SanctionResponse;
import org.example.sogone.admin.sanction.SanctionService;
import org.example.sogone.admin.user.AdminUserDtos.RoleRequest;
import org.example.sogone.admin.user.AdminUserDtos.RoleResponse;
import org.example.sogone.admin.user.AdminUserDtos.UserDetail;
import org.example.sogone.admin.user.AdminUserDtos.UserRow;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 운영자 사용자 관리 (ADMIN 전용) */
@Tag(name = "15. 운영자")
@RestController
@RequiredArgsConstructor
public class AdminUserController {
	private final AdminUserService adminUserService;
	private final SanctionService sanctionService;

	@Operation(summary = "사용자 검색")
	@GetMapping("/api/admin/users")
	public ResponseEntity<ApiResponse<PageResponse<UserRow>>> search(
		@RequestParam(required = false) String q,
		@RequestParam(required = false) String status,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
		return ResponseEntity.ok(ApiResponse.ok(adminUserService.search(q, status, page, size)));
	}

	@Operation(summary = "사용자 상세")
	@GetMapping("/api/admin/users/{userId}")
	public ResponseEntity<ApiResponse<UserDetail>> detail(@PathVariable Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(adminUserService.detail(userId)));
	}

	@Operation(summary = "제재 (경고·이용 제한·영구 제한 요청)")
	@PostMapping("/api/admin/users/{userId}/sanctions")
	public ResponseEntity<ApiResponse<SanctionResponse>> sanction(
		@AuthenticationPrincipal Long adminId, @PathVariable Long userId,
		@Valid @RequestBody SanctionRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(ApiResponse.ok(sanctionService.apply(adminId, userId, request)));
	}

	@Operation(summary = "영구 제한 2차 승인")
	@PostMapping("/api/admin/sanctions/{sanctionId}/approve")
	public ResponseEntity<ApiResponse<SanctionResponse>> approve(
		@AuthenticationPrincipal Long adminId, @PathVariable Long sanctionId) {
		return ResponseEntity.ok(ApiResponse.ok(sanctionService.approve(adminId, sanctionId)));
	}

	@Operation(summary = "제한 해제")
	@PostMapping("/api/admin/users/{userId}/sanctions/lift")
	public ResponseEntity<ApiResponse<SanctionResponse>> lift(
		@AuthenticationPrincipal Long adminId, @PathVariable Long userId, @Valid @RequestBody LiftRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(ApiResponse.ok(sanctionService.lift(adminId, userId, request.reason())));
	}

	@Operation(summary = "권한 변경")
	@PutMapping("/api/admin/users/{userId}/role")
	public ResponseEntity<ApiResponse<RoleResponse>> changeRole(
		@AuthenticationPrincipal Long adminId, @PathVariable Long userId, @Valid @RequestBody RoleRequest request) {
		return ResponseEntity.ok(ApiResponse.ok(adminUserService.changeRole(adminId, userId, request.role())));
	}

	@Operation(summary = "강제 로그아웃")
	@PostMapping("/api/admin/users/{userId}/force-logout")
	public ResponseEntity<Void> forceLogout(@AuthenticationPrincipal Long adminId, @PathVariable Long userId) {
		adminUserService.forceLogout(adminId, userId);
		return ResponseEntity.noContent().build();
	}
}
