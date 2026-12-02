package org.example.sogone.onboarding.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogSearchType;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.onboarding.repository.OnboardingRepository;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 온보딩 아티스트 시드 (장르별 12명).
 * onboarding_artists는 artists(Apple ID)를 참조하므로 SQL 시드로 넣을 수 없다 → seed/onboarding-artists.json의
 * 아티스트 이름을 Apple에서 검색해 첫 번째 결과를 저장·등록한다. 이미 아티스트가 있는 장르는 건너뛴다(여러 번 실행해도 안전).
 * 검색 결과가 다른 아티스트일 수 있으니 실행 후 운영자 화면(16-9)에서 확인·수정한다
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnboardingArtistSeeder {
	private static final String SEED_FILE = "seed/onboarding-artists.json";

	private final OnboardingRepository onboardingRepository;
	private final AppleMusicClient appleMusicClient;
	private final CatalogEnsureService catalogEnsureService;
	private final ObjectMapper objectMapper;

	/** @return 장르 slug → 이번에 등록한 아티스트 수 (건너뛴 장르는 0) */
	public Map<String, Integer> seed() {
		Map<String, Integer> result = new LinkedHashMap<>();
		readSeed().forEach((slug, names) -> {
			Long genreId = onboardingRepository.findGenreIdBySlug(slug);
			if (genreId == null || onboardingRepository.countArtists(genreId) > 0) {
				result.put(slug, 0);
				return;
			}
			int added = 0;
			for (String name : names) {
				try {
					List<CatalogArtist> found = appleMusicClient.searchByType(name, CatalogSearchType.ARTISTS, 1, 0).artists();
					if (found.isEmpty()) {
						log.warn("온보딩 시드: Apple에서 찾지 못함 {} / {}", slug, name);
						continue;
					}
					Long artistId = catalogEnsureService.ensureArtist(found.getFirst().appleId());
					onboardingRepository.addArtist(genreId, artistId, ++added);
				} catch (BusinessException e) {
					log.warn("온보딩 시드 실패 {} / {} : {}", slug, name, e.getErrorCode());
				}
			}
			result.put(slug, added);
		});
		return result;
	}

	private Map<String, List<String>> readSeed() {
		try (InputStream in = new ClassPathResource(SEED_FILE).getInputStream()) {
			return objectMapper.readValue(in, new TypeReference<LinkedHashMap<String, List<String>>>() {
			});
		} catch (IOException e) {
			throw new IllegalStateException("온보딩 시드 파일을 읽을 수 없습니다: " + SEED_FILE, e);
		}
	}
}
