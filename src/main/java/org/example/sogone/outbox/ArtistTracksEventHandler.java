package org.example.sogone.outbox;

import java.util.Set;

import org.example.sogone.music.service.ArtistTrackFillService;
import org.example.sogone.recommendation.service.CandidateService;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 아티스트 인기곡 저장 → (사용자가 있으면) 그 사용자의 추천 후보 다시 계산. Apple 장애면 나중에 다시 시도한다 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArtistTracksEventHandler implements OutboxEventHandler {
	private final ArtistTrackFillService artistTrackFillService;
	private final CandidateService candidateService;
	private final ObjectMapper objectMapper;

	@Override
	public Set<String> eventTypes() {
		return Set.of(OutboxEventTypes.ARTIST_TRACKS_REQUESTED);
	}

	@Override
	public void handle(OutboxEvent event) {
		JsonNode payload = objectMapper.readTree(event.payload());
		String artistAppleId = payload.path("artistAppleId").asString();
		int saved = artistTrackFillService.fill(artistAppleId, payload.path("limit").asInt());
		log.info("아티스트 인기곡 저장: {} → {}곡", artistAppleId, saved);

		if (payload.hasNonNull("userId") && candidateService.isOnboarded(payload.path("userId").asLong())) {
			candidateService.rebuild(payload.path("userId").asLong());
		}
	}
}
