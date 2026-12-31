package org.example.sogone.admin.artist;

import java.time.Duration;
import java.util.List;

import org.example.sogone.music.repository.ArtistTrackFillRepository;
import org.example.sogone.outbox.ArtistTracksEvents;
import org.example.sogone.outbox.OutboxEventTypes;
import org.example.sogone.outbox.OutboxRepository;
import org.example.sogone.recommendation.service.CandidateService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * 추천에 쓸 기본 곡 채우기 예약: 온보딩·팔로우 아티스트의 인기곡 저장 → 모든 사용자의 추천 후보 다시 계산.
 * outbox는 한 번에 하나씩 처리하므로, 푸시 알림이 밀리지 않게 아티스트마다 간격을 둔다
 */
@Service
@RequiredArgsConstructor
public class AdminArtistTrackService {
	private static final int ONBOARDING_TRACKS = 5;
	private static final Duration INTERVAL = Duration.ofSeconds(3);
	private static final Duration REBUILD_WAIT = Duration.ofSeconds(30);

	private final ArtistTrackFillRepository artistTrackFillRepository;
	private final ArtistTracksEvents artistTracksEvents;
	private final OutboxRepository outboxRepository;
	private final CandidateService candidateService;

	/** @param artists 예약한 아티스트 수, users 끝난 뒤 추천을 다시 계산할 사용자 수, estimatedMinutes 예상 시간(분) */
	public record FillResult(int artists, int users, long estimatedMinutes) {
	}

	@Transactional
	public FillResult requestFill() {
		var targets = artistTrackFillRepository.findTargets();
		Duration delay = Duration.ZERO;
		for (var target : targets) {
			artistTracksEvents.request(target.appleId(),
				target.followed() ? ArtistTracksEvents.FOLLOWED_TRACKS : ONBOARDING_TRACKS, null, delay);
			delay = delay.plus(INTERVAL);
		}

		Duration rebuildAt = delay.plus(REBUILD_WAIT);
		List<Long> users = candidateService.findTargets();
		users.forEach(userId -> outboxRepository.append("USER", userId, OutboxEventTypes.CANDIDATES_REQUESTED,
			"{\"userId\":%d}".formatted(userId), rebuildAt));
		return new FillResult(targets.size(), users.size(), rebuildAt.toMinutes() + 1);
	}
}
