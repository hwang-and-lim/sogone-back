package org.example.sogone.recommendation.controller;

import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.recommendation.RecWeights;
import org.example.sogone.recommendation.dto.FeedbackRequest;
import org.example.sogone.recommendation.dto.HomeResponse;
import org.example.sogone.recommendation.dto.HomeSection;
import org.example.sogone.recommendation.dto.ImpressionActionRequest;
import org.example.sogone.recommendation.dto.RecSection;
import org.example.sogone.recommendation.service.RecommendationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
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

@Tag(name = "9. 추천·홈")
@RestController
@RequiredArgsConstructor
public class RecommendationController {
	private final RecommendationService recommendationService;

	@Operation(summary = "홈 화면")
	@GetMapping("/api/home")
	public ResponseEntity<ApiResponse<HomeResponse>> home(@AuthenticationPrincipal Long userId) {
		return ResponseEntity.ok(ApiResponse.ok(recommendationService.home(userId)));
	}

	@Operation(summary = "섹션 새로고침")
	@GetMapping("/api/recommendations/{section}")
	public ResponseEntity<ApiResponse<HomeSection>> section(
		@AuthenticationPrincipal Long userId,
		@PathVariable RecSection section,
		@RequestParam(defaultValue = "" + RecWeights.SECTION_SIZE) int size) {
		return ResponseEntity.ok(ApiResponse.ok(recommendationService.section(userId, section, size)));
	}

	@Operation(summary = "관심 없어요·이미 알아요")
	@PutMapping("/api/recommendations/feedback/{appleId}")
	public ResponseEntity<Void> feedback(
		@AuthenticationPrincipal Long userId,
		@PathVariable String appleId,
		@Valid @RequestBody FeedbackRequest request) {
		recommendationService.feedback(userId, appleId, request);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "피드백 취소")
	@DeleteMapping("/api/recommendations/feedback/{appleId}")
	public ResponseEntity<Void> deleteFeedback(@AuthenticationPrincipal Long userId, @PathVariable String appleId) {
		recommendationService.deleteFeedback(userId, appleId);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "추천 반응 기록")
	@PostMapping("/api/recommendations/impressions/{impressionId}/action")
	public ResponseEntity<Void> action(
		@AuthenticationPrincipal Long userId,
		@PathVariable Long impressionId,
		@Valid @RequestBody ImpressionActionRequest request) {
		recommendationService.action(userId, impressionId, request.action());
		return ResponseEntity.noContent().build();
	}
}
