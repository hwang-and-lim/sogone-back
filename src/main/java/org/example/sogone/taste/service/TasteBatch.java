package org.example.sogone.taste.service;

import org.example.sogone.taste.TasteProperties;
import org.example.sogone.taste.repository.SimilarTrackRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 매일 새벽 취향 배치: 전체 사용자 취향 프로필 → 곡 유사도(CONTENT, 조건이 되면 CF).
 * 유사도는 출처별로 지우고 다시 넣는 것을 한 트랜잭션으로 해서, 계산 중에도 이전 결과가 보인다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TasteBatch {
	private final TasteProfileService tasteProfileService;
	private final SimilarTrackRepository similarTrackRepository;
	private final TransactionTemplate transactionTemplate;
	private final TasteProperties properties;

	@Scheduled(cron = "${taste.batch-cron:0 0 4 * * *}", zone = "Asia/Seoul")
	public void run() {
		recomputeAllProfiles();
		rebuildSimilarTracks();
	}

	public void recomputeAllProfiles() {
		int failed = 0;
		var users = tasteProfileService.findTargets();
		for (Long userId : users) {
			try {
				tasteProfileService.recompute(userId);
			} catch (RuntimeException e) {
				failed++;
				log.warn("취향 프로필 계산 실패: userId={}", userId, e);
			}
		}
		log.info("취향 프로필 계산: {}명 (실패 {})", users.size(), failed);
	}

	public void rebuildSimilarTracks() {
		Integer content = transactionTemplate.execute(status -> similarTrackRepository.rebuildContent());
		log.info("비슷한 곡(CONTENT) 계산: {}쌍", content);
		if (!properties.cfEnabled()) {
			return;
		}
		long ratings = similarTrackRepository.countRatings();
		if (ratings < properties.minTotalRatings()) {
			log.info("비슷한 곡(CF) 건너뜀: 평가 {}개 < {}", ratings, properties.minTotalRatings());
			return;
		}
		Integer cf = transactionTemplate.execute(
			status -> similarTrackRepository.rebuildCf(properties.minCommonUsers()));
		log.info("비슷한 곡(CF) 계산: {}쌍", cf);
	}
}
