package org.example.sogone.admin.tag;

import java.util.List;

import org.example.sogone.admin.tag.AdminTagDtos.Candidate;
import org.example.sogone.admin.tag.AdminTagDtos.MergeRequest;
import org.example.sogone.admin.tag.AdminTagDtos.MergeSuggestion;
import org.example.sogone.admin.tag.AdminTagDtos.PromoteRequest;
import org.example.sogone.admin.tag.AdminTagDtos.StatusRequest;
import org.example.sogone.admin.tag.AdminTagDtos.TagRow;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 운영자 태그 관리 (ADMIN 전용) */
@Tag(name = "15. 운영자")
@RestController
@RequestMapping("/api/admin/tags")
@RequiredArgsConstructor
public class AdminTagController {
	private final AdminTagService adminTagService;

	@Operation(summary = "태그 승격 후보")
	@GetMapping("/candidates")
	public ResponseEntity<ApiResponse<PageResponse<Candidate>>> candidates(
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
		return ResponseEntity.ok(ApiResponse.ok(adminTagService.candidates(page, size)));
	}

	@Operation(summary = "태그 묶기 제안")
	@GetMapping("/merge-suggestions")
	public ResponseEntity<ApiResponse<List<MergeSuggestion>>> mergeSuggestions() {
		return ResponseEntity.ok(ApiResponse.ok(adminTagService.mergeSuggestions()));
	}

	@Operation(summary = "태그 검색")
	@GetMapping
	public ResponseEntity<ApiResponse<PageResponse<TagRow>>> search(
		@RequestParam(required = false) String q,
		@RequestParam(required = false) Boolean official,
		@RequestParam(required = false) String status,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
		return ResponseEntity.ok(ApiResponse.ok(adminTagService.search(q, official, status, page, size)));
	}

	@Operation(summary = "공식 태그로 승격")
	@PostMapping("/{tagId}/promote")
	public ResponseEntity<Void> promote(@AuthenticationPrincipal Long adminId, @PathVariable Long tagId,
		@Valid @RequestBody PromoteRequest request) {
		adminTagService.promote(adminId, tagId, request);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "대표 태그로 묶기")
	@PostMapping("/{tagId}/merge")
	public ResponseEntity<Void> merge(@AuthenticationPrincipal Long adminId, @PathVariable Long tagId,
		@Valid @RequestBody MergeRequest request) {
		adminTagService.merge(adminId, tagId, request.canonicalTagId());
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "묶기 풀기")
	@PostMapping("/{tagId}/unmerge")
	public ResponseEntity<Void> unmerge(@AuthenticationPrincipal Long adminId, @PathVariable Long tagId) {
		adminTagService.unmerge(adminId, tagId);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "태그 상태 변경 (숨김·복구·은퇴)")
	@PutMapping("/{tagId}/status")
	public ResponseEntity<Void> changeStatus(@AuthenticationPrincipal Long adminId, @PathVariable Long tagId,
		@Valid @RequestBody StatusRequest request) {
		adminTagService.changeStatus(adminId, tagId, request.status());
		return ResponseEntity.noContent().build();
	}
}
