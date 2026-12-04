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

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 운영자 사용자 관리 (ADMIN 전용) */
@RestController
@RequiredArgsConstructor
public class AdminUserController {
	private final AdminUserService adminUserService;
	private final SanctionService sanctionService;

	@GetMapping("/api/admin/users")
	public ResponseEntity<ApiResponse<PageResponse<UserRow>>> search(
		@RequestParam(required = false) String q,
		@RequestParam(required = false) String status,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
		return ResponseEntity.ok(ApiResponse.ok(adminUserService.search(q, status, page, size)));
	}

	@GetMapping("/api/admin/users/{userId}")
	public ResponseEntity<ApiResponse<UserDetail>> detail(@PathVariable Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(adminUserService.detail(userId)));
	}

	@PostMapping("/api/admin/users/{userId}/sanctions")
	public ResponseEntity<ApiResponse<SanctionResponse>> sanction(
		@AuthenticationPrincipal Long adminId, @PathVariable Long userId,
		@Valid @RequestBody SanctionRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(ApiResponse.ok(sanctionService.apply(adminId, userId, request)));
	}

	@PostMapping("/api/admin/sanctions/{sanctionId}/approve")
	public ResponseEntity<ApiResponse<SanctionResponse>> approve(
		@AuthenticationPrincipal Long adminId, @PathVariable Long sanctionId) {
		return ResponseEntity.ok(ApiResponse.ok(sanctionService.approve(adminId, sanctionId)));
	}

	@PostMapping("/api/admin/users/{userId}/sanctions/lift")
	public ResponseEntity<ApiResponse<SanctionResponse>> lift(
		@AuthenticationPrincipal Long adminId, @PathVariable Long userId, @Valid @RequestBody LiftRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(ApiResponse.ok(sanctionService.lift(adminId, userId, request.reason())));
	}

	@PutMapping("/api/admin/users/{userId}/role")
	public ResponseEntity<ApiResponse<RoleResponse>> changeRole(
		@AuthenticationPrincipal Long adminId, @PathVariable Long userId, @Valid @RequestBody RoleRequest request) {
		return ResponseEntity.ok(ApiResponse.ok(adminUserService.changeRole(adminId, userId, request.role())));
	}

	@PostMapping("/api/admin/users/{userId}/force-logout")
	public ResponseEntity<Void> forceLogout(@AuthenticationPrincipal Long adminId, @PathVariable Long userId) {
		adminUserService.forceLogout(adminId, userId);
		return ResponseEntity.noContent().build();
	}
}
