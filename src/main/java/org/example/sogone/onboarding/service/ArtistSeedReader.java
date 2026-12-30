package org.example.sogone.onboarding.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** seed/onboarding-artists.json: 장르 slug → 아티스트 이름 목록 (온보딩 아티스트·장르별 곡 시드가 함께 쓴다) */
@Component
@RequiredArgsConstructor
public class ArtistSeedReader {
	private static final String SEED_FILE = "seed/onboarding-artists.json";

	private final ObjectMapper objectMapper;

	public Map<String, List<String>> read() {
		try (InputStream in = new ClassPathResource(SEED_FILE).getInputStream()) {
			return objectMapper.readValue(in, new TypeReference<LinkedHashMap<String, List<String>>>() {
			});
		} catch (IOException e) {
			throw new IllegalStateException("온보딩 시드 파일을 읽을 수 없습니다: " + SEED_FILE, e);
		}
	}
}
