package org.example.sogone.admin.sanction;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 매시간 기간이 지난 이용 제한을 푼다.
 * 배치 전이라도 쓰기 API는 UserRestrictionGuard가 restricted_until을 보고 허용한다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SanctionExpiryBatch {
	private final SanctionRepository sanctionRepository;

	@Scheduled(cron = "${admin.sanction-expiry-cron:0 0 * * * *}")
	public void releaseExpired() {
		int released = sanctionRepository.releaseExpired();
		if (released > 0) {
			log.info("이용 제한 만료 해제: {}명", released);
		}
	}
}
