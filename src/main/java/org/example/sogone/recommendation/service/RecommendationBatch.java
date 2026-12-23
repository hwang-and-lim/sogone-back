package org.example.sogone.recommendation.service;

import java.time.LocalDate;
import java.util.List;

import org.example.sogone.recommendation.repository.RecommendationRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 추천 배치.
 * - 새벽: 취향 배치(04:00) 뒤 전체 사용자 후보 다시 계산 (기본 04:30)
 * - 자정: 오늘의 추천 만들기
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecommendationBatch {
	private final CandidateService candidateService;
	private final RecommendationService recommendationService;
	private final RecommendationRepository recommendationRepository;
	private final TransactionTemplate transactionTemplate;

	@Scheduled(cron = "${recommendation.candidate-cron:0 30 4 * * *}", zone = "Asia/Seoul")
	public void rebuildCandidates() {
		List<Long> users = candidateService.findTargets();
		int failed = 0;
		for (Long userId : users) {
			try {
				candidateService.rebuild(userId);
			} catch (RuntimeException e) {
				failed++;
				log.warn("추천 후보 계산 실패: userId={}", userId, e);
			}
		}
		log.info("추천 후보 계산: {}명 (실패 {})", users.size(), failed);
	}

	@Scheduled(cron = "${recommendation.daily-cron:0 0 0 * * *}", zone = "Asia/Seoul")
	public void createDailyPicks() {
		LocalDate today = LocalDate.now(CandidateService.ZONE);
		List<Long> users = recommendationRepository.findUsersWithCandidates();
		for (Long userId : users) {
			try {
				transactionTemplate.executeWithoutResult(status -> recommendationService.ensureDailyPicks(userId, today));
			} catch (RuntimeException e) {
				log.warn("오늘의 추천 만들기 실패: userId={}", userId, e);
			}
		}
		log.info("오늘의 추천: {}명", users.size());
	}
}
