package org.example.sogone.music.service;

import java.util.List;
import java.util.Set;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.InstrumentalTitles;
import org.example.sogone.music.repository.ArtistTrackFillRepository;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 * 아티스트의 인기곡을 미리 저장한다 (추천은 DB에 있는 곡에서만 고르므로).
 * 인기곡 응답에는 앨범 id가 없어, 아직 없는 곡만 모아 Apple에서 한 번에 다시 받는다
 */
@Service
@RequiredArgsConstructor
public class ArtistTrackFillService {
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;
	private final ArtistTrackFillRepository artistTrackFillRepository;

	/**
	 * 인기곡 상위 limit곡 중 아직 없는 곡을 저장한다. 여러 번 실행해도 안전하다.
	 * @return 이번에 저장한 곡 수 (Apple에 없는 아티스트면 0)
	 */
	public int fill(String artistAppleId, int limit) {
		List<String> top = appleMusicClient.getArtist(artistAppleId).map(CatalogArtistDetail::topTracks)
			.orElse(List.of()).stream()
			.filter(track -> track.available() && !InstrumentalTitles.isInstrumental(track.title()))
			.map(CatalogTrack::appleId)
			.distinct().limit(limit).toList();
		Set<String> saved = artistTrackFillRepository.findSavedTrackIds(top);
		List<String> missing = top.stream().filter(id -> !saved.contains(id)).toList();
		if (missing.isEmpty()) {
			return 0;
		}
		List<CatalogTrack> tracks = appleMusicClient.getTracks(missing).stream()
			.filter(track -> track.album() != null)   // 앨범이 없으면 저장할 수 없다
			.toList();
		tracks.forEach(catalogUpsertService::trackUpsert);
		return tracks.size();
	}
}
