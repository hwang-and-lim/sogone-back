package org.example.sogone.admin.genre;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.InstrumentalTitles;
import org.example.sogone.music.repository.CatalogUpsertRepository;
import org.example.sogone.music.repository.GenreQueryRepository;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.onboarding.repository.OnboardingRepository;
import org.example.sogone.onboarding.service.ArtistSeedReader;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 장르별 곡 시드: 장르 카드에 보여 줄 앨범 표지가 없는 장르에 곡을 몇 개 저장한다.
 * 시드 파일의 아티스트 이름으로 곡을 검색해 대표 장르가 그 장르인 곡만 고른다
 * (Apple이 정한 곡 장르가 아티스트를 넣어 둔 장르와 다를 수 있다).
 * 표지가 이미 있는 장르는 건너뛴다(여러 번 실행해도 안전). Apple 호출이 많아 트랜잭션을 잡지 않는다
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GenreTrackSeeder {
	private static final int TRACKS_PER_GENRE = 3;
	private static final int SEARCH_LIMIT = 10;

	private final ArtistSeedReader artistSeedReader;
	private final OnboardingRepository onboardingRepository;
	private final GenreQueryRepository genreQueryRepository;
	private final CatalogUpsertRepository catalogUpsertRepository;
	private final AppleMusicClient appleMusicClient;
	private final CatalogEnsureService catalogEnsureService;

	/** @return 장르 slug → 이번에 저장한 곡 수 (건너뛴 장르는 0) */
	public Map<String, Integer> seed() {
		Set<Long> genresWithArtwork = genreQueryRepository.findArtworkUrls().keySet();
		Map<String, Integer> result = new LinkedHashMap<>();
		artistSeedReader.read().forEach((slug, names) -> {
			Long genreId = onboardingRepository.findGenreIdBySlug(slug);
			boolean skip = genreId == null || genresWithArtwork.contains(genreId);
			result.put(slug, skip ? 0 : seedGenre(slug, genreId, names));
		});
		return result;
	}

	private int seedGenre(String slug, Long genreId, List<String> artistNames) {
		int added = 0;
		for (String name : artistNames) {
			if (added == TRACKS_PER_GENRE) {
				break;
			}
			try {
				Optional<CatalogTrack> track = appleMusicClient.searchTracks(name, SEARCH_LIMIT, 0).stream()
					.filter(t -> t.available() && t.artworkUrl() != null)
					.filter(t -> !InstrumentalTitles.isInstrumental(t.title()))
					.filter(t -> genreId.equals(primaryGenreId(t)))
					.findFirst();
				if (track.isEmpty()) {
					log.warn("장르 곡 시드: 장르가 맞는 곡이 없음 {} / {}", slug, name);
					continue;
				}
				catalogEnsureService.ensureTrack(track.get().appleId());
				added++;
			} catch (BusinessException e) {
				log.warn("장르 곡 시드 실패 {} / {} : {}", slug, name, e.getErrorCode());
			}
		}
		return added;
	}

	// 저장할 때와 같은 규칙: Apple 장르 순서에서 처음으로 매핑되는 장르가 대표 장르
	private Long primaryGenreId(CatalogTrack track) {
		List<String> names = track.genreNames() == null ? List.of() : track.genreNames();
		Map<String, Long> mapped = catalogUpsertRepository.findGenreIdsByAppleNames(names);
		return names.stream().map(mapped::get).filter(Objects::nonNull).findFirst().orElse(null);
	}
}
