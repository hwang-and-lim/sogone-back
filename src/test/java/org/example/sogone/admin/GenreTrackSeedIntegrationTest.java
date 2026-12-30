package org.example.sogone.admin;

import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.AppleMusicRateLimitException;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.onboarding.service.ArtistSeedReader;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** 장르별 곡 초기 채우기 (POST /api/admin/genres/seed-tracks) */
class GenreTrackSeedIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;
	@Autowired
	ArtistSeedReader artistSeedReader;

	private String key;
	private List<String> jazzArtists;

	@BeforeEach
	void setUp() {
		key = UUID.randomUUID().toString().substring(0, 8);
		jazzArtists = artistSeedReader.read().get("jazz");
		jdbcTemplate.update("UPDATE albums SET artwork_url = NULL");   // 다른 테스트가 만든 표지 제거

		// 재즈 아티스트를 검색하면 [장르가 다른 곡, 표지 없는 곡, 재즈 곡], 나머지는 결과 없음
		given(appleMusicClient.searchTracks(anyString(), anyInt(), any())).willAnswer(inv -> {
			int i = jazzArtists.indexOf(inv.<String>getArgument(0));
			return i < 0 ? List.of() : List.of(track("POP" + i, "팝", "x.jpg"), track("NOART" + i, "재즈", null),
				track("JAZZ" + i, "재즈", "jazz.jpg"));
		});
		given(appleMusicClient.getTrack(anyString()))
			.willAnswer(inv -> Optional.of(track(inv.<String>getArgument(0).split("-")[0], "재즈", "jazz.jpg")));
	}

	@Test
	void 표지가_없는_장르에_장르가_맞는_곡을_3곡까지_저장하고_다시_실행하면_건너뛴다() throws Exception {
		String admin = newAdmin().bearer();

		seed(admin).andExpect(status().isOk())
			.andExpect(jsonPath("$.data.jazz").value(3))
			.andExpect(jsonPath("$.data.pop").value(0));   // 검색 결과가 없는 장르
		then(appleMusicClient).should(never()).getTrack(startsWith("POP"));
		then(appleMusicClient).should(never()).getTrack(startsWith("NOART"));
		mockMvc.perform(get("/api/genres"))
			.andExpect(jsonPath("$.data[?(@.slug == 'jazz')].artworkUrl", contains("jazz.jpg")));

		seed(admin).andExpect(jsonPath("$.data.jazz").value(0));
	}

	@Test
	void Apple_호출이_실패한_아티스트는_건너뛰고_계속한다() throws Exception {
		given(appleMusicClient.searchTracks(eq(jazzArtists.getFirst()), anyInt(), any()))
			.willThrow(new AppleMusicRateLimitException());

		seed(newAdmin().bearer()).andExpect(status().isOk()).andExpect(jsonPath("$.data.jazz").value(3));
	}

	@Test
	void 운영자만_실행할_수_있다() throws Exception {
		mockMvc.perform(post("/api/admin/genres/seed-tracks")).andExpect(status().isUnauthorized());
		seed(newUser().bearer()).andExpect(status().isForbidden());
		then(appleMusicClient).shouldHaveNoInteractions();
	}

	private ResultActions seed(String bearer) throws Exception {
		return mockMvc.perform(post("/api/admin/genres/seed-tracks").header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private CatalogTrack track(String name, String genre, String artworkUrl) {
		String id = name + "-" + key;
		CatalogAlbum album = new CatalogAlbum("AL-" + id, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null, null, 1,
			true, List.of(genre), null, artworkUrl, null);
		return new CatalogTrack(id, null, "곡 " + name, "가수", "앨범", 1L, LocalDate.of(2025, 1, 1), null, null, 1, 1,
			List.of(genre), null, null, artworkUrl, null, true, album,
			List.of(new CatalogArtist("AR-" + key, "가수", null, null)));
	}
}
