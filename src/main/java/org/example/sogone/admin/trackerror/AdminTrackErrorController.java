package org.example.sogone.admin.trackerror;

import org.example.sogone.admin.trackerror.TrackErrorDtos.ResolveRequest;
import org.example.sogone.admin.trackerror.TrackErrorDtos.ResolveResponse;
import org.example.sogone.admin.trackerror.TrackErrorDtos.TrackErrorGroup;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 운영자 곡 정보 오류 (ADMIN 전용) */
@Tag(name = "15. 운영자")
@RestController
@RequiredArgsConstructor
public class AdminTrackErrorController {
	private final AdminTrackErrorService adminTrackErrorService;

	@Operation(summary = "곡 정보 오류 (곡별로 묶음)")
	@GetMapping("/api/admin/track-errors")
	public ResponseEntity<ApiResponse<PageResponse<TrackErrorGroup>>> list(
		@RequestParam(defaultValue = "PENDING") String status,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
		return ResponseEntity.ok(ApiResponse.ok(adminTrackErrorService.list(status, page, size)));
	}

	@Operation(summary = "곡 정보 오류 처리")
	@PostMapping("/api/admin/track-errors/tracks/{trackId}/resolve")
	public ResponseEntity<ApiResponse<ResolveResponse>> resolve(@AuthenticationPrincipal Long adminId,
		@PathVariable Long trackId, @Valid @RequestBody ResolveRequest request) {
		return ResponseEntity.ok(ApiResponse.ok(adminTrackErrorService.resolve(adminId, trackId, request)));
	}
}
