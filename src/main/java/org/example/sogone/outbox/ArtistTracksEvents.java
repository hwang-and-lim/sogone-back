package org.example.sogone.outbox;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/** 아티스트 인기곡 저장 요청 기록. 부르는 쪽 트랜잭션과 함께 커밋된다 */
@Component
@RequiredArgsConstructor
public class ArtistTracksEvents {
	/** 사용자가 고른 아티스트에게서 저장할 곡 수 */
	public static final int FOLLOWED_TRACKS = 10;

	private final OutboxRepository outboxRepository;
	private final ObjectMapper objectMapper;

	/** 새로 팔로우한 아티스트: 저장한 뒤 이 사용자의 추천 후보를 다시 계산한다 */
	public void requestForUser(String artistAppleId, Long userId) {
		request(artistAppleId, FOLLOWED_TRACKS, userId, Duration.ZERO);
	}

	/** @param userId 저장한 뒤 추천 후보를 다시 계산할 사용자 (없으면 null) */
	public void request(String artistAppleId, int limit, Long userId, Duration delay) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("artistAppleId", artistAppleId);
		payload.put("limit", limit);
		if (userId != null) {
			payload.put("userId", userId);
		}
		outboxRepository.append("ARTIST", artistAppleId, OutboxEventTypes.ARTIST_TRACKS_REQUESTED,
			objectMapper.writeValueAsString(payload), delay);
	}
}
