package org.example.sogone.collection.controller;

import java.util.List;

import org.example.sogone.collection.dto.CollectionCard;
import org.example.sogone.collection.dto.CollectionCreateRequest;
import org.example.sogone.collection.dto.CollectionDetail;
import org.example.sogone.collection.dto.CollectionItemRequest;
import org.example.sogone.collection.dto.CollectionOrderRequest;
import org.example.sogone.collection.dto.CollectionSort;
import org.example.sogone.collection.dto.CollectionUpdateRequest;
import org.example.sogone.collection.service.CollectionService;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.global.common.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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

/** 컬렉션 (목록·상세는 공개, 그 밖은 로그인) */
@Tag(name = "10. 컬렉션")
@RestController
@RequiredArgsConstructor
public class CollectionController {
	private final CollectionService collectionService;

	@Operation(summary = "공개 컬렉션 둘러보기")
	@GetMapping("/api/collections")
	public ResponseEntity<ApiResponse<PageResponse<CollectionCard>>> explore(
		@RequestParam(defaultValue = "POPULAR") CollectionSort sort,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(collectionService.explore(sort, viewerId, page, size)));
	}

	@Operation(summary = "내 컬렉션 전체")
	@GetMapping("/api/me/collections")
	public ResponseEntity<ApiResponse<List<CollectionCard>>> getMine(
		@RequestParam(required = false) String containsTrack, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(collectionService.getMine(userId, containsTrack)));
	}

	/** 사용자의 컬렉션 (API 문서 4-4) */
	@Operation(summary = "사용자의 공개 컬렉션")
	@GetMapping("/api/users/{userId}/collections")
	public ResponseEntity<ApiResponse<PageResponse<CollectionCard>>> getUserCollections(
		@PathVariable Long userId,
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size,
		@AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(collectionService.getUserCollections(userId, viewerId, page, size)));
	}

	@Operation(summary = "컬렉션 만들기")
	@PostMapping("/api/collections")
	public ResponseEntity<ApiResponse<CollectionDetail>> create(
		@Valid @RequestBody CollectionCreateRequest request, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(collectionService.create(userId, request)));
	}

	@Operation(summary = "컬렉션 상세")
	@GetMapping("/api/collections/{collectionId}")
	public ResponseEntity<ApiResponse<CollectionDetail>> getDetail(
		@PathVariable Long collectionId, @AuthenticationPrincipal Long viewerId) {
		return ResponseEntity.ok(ApiResponse.ok(collectionService.getDetail(collectionId, viewerId)));
	}

	@Operation(summary = "컬렉션 수정")
	@PatchMapping("/api/collections/{collectionId}")
	public ResponseEntity<ApiResponse<CollectionDetail>> update(@PathVariable Long collectionId,
		@Valid @RequestBody CollectionUpdateRequest request, @AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(collectionService.update(userId, collectionId, request)));
	}

	@Operation(summary = "컬렉션 삭제")
	@DeleteMapping("/api/collections/{collectionId}")
	public ResponseEntity<Void> delete(@PathVariable Long collectionId, @AuthenticationPrincipal Long userId) {
		collectionService.delete(userId, collectionId);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "곡 담기")
	@PostMapping("/api/collections/{collectionId}/items")
	public ResponseEntity<Void> addItem(@PathVariable Long collectionId,
		@Valid @RequestBody CollectionItemRequest request, @AuthenticationPrincipal Long userId) {
		collectionService.addItem(userId, collectionId, request.appleId());
		return ResponseEntity.status(HttpStatus.CREATED).build();
	}

	@Operation(summary = "곡 빼기")
	@DeleteMapping("/api/collections/{collectionId}/items/{appleId}")
	public ResponseEntity<Void> removeItem(@PathVariable Long collectionId, @PathVariable String appleId,
		@AuthenticationPrincipal Long userId) {
		collectionService.removeItem(userId, collectionId, appleId);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "곡 순서 바꾸기")
	@PutMapping("/api/collections/{collectionId}/items/order")
	public ResponseEntity<Void> reorder(@PathVariable Long collectionId,
		@Valid @RequestBody CollectionOrderRequest request, @AuthenticationPrincipal Long userId) {
		collectionService.reorder(userId, collectionId, request.appleIds());
		return ResponseEntity.noContent().build();
	}
}
