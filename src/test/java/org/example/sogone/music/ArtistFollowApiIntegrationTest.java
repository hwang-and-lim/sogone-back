package org.example.sogone.music;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.resilience.AppleMusicUnavailableException;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 아티스트 팔로우·취소 API (PUT/DELETE /api/artists/{appleId}/follow) 통합 테스트.
 * - 여러 번 호출해도 204, 팔로워 수는 한 번만 바뀐다
 * - DB에 없는 아티스트는 Apple에서 가져와 저장한 뒤 팔로우
 */
class ArtistFollowApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	private String artistId;
	private String token;
	private Long userId;

	@BeforeEach
	void setUp() throws Exception {
		artistId = "AR" + ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		String email = uniqueEmail();
		token = data(signup(email, "IOS")).path("accessToken").asString();
		userId = jdbcTemplate.queryForObject("SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, email);
		given(appleMusicClient.getArtist(artistId)).willReturn(Optional.of(detail()));
	}

	@Test
	void DB에_없는_아티스트를_팔로우하면_먼저_저장하고_팔로우한다() throws Exception {
		follow(token).andExpect(status().isNoContent());

		assertThat(followSource()).isEqualTo("ARTIST_PAGE");
		assertThat(followerCount()).isEqualTo(1);
		verify(appleMusicClient, times(1)).getArtist(artistId);
	}

	@Test
	void 이미_팔로우_중이어도_204이고_팔로워_수는_한_번만_늘어난다() throws Exception {
		follow(token).andExpect(status().isNoContent());
		follow(token).andExpect(status().isNoContent());

		assertThat(followerCount()).isEqualTo(1);
		verify(appleMusicClient, times(1)).getArtist(artistId);   // 두 번째는 DB에 있으므로 Apple 호출 없음
	}

	@Test
	void 여러_사용자가_팔로우하면_팔로워_수가_사람_수만큼_늘어난다() throws Exception {
		String otherToken = data(signup(uniqueEmail(), "IOS")).path("accessToken").asString();

		follow(token).andExpect(status().isNoContent());
		follow(otherToken).andExpect(status().isNoContent());

		assertThat(followerCount()).isEqualTo(2);
	}

	@Test
	void 팔로우_취소는_여러_번_호출해도_204이고_팔로워_수는_0_아래로_내려가지_않는다() throws Exception {
		follow(token).andExpect(status().isNoContent());

		unfollow(token).andExpect(status().isNoContent());
		unfollow(token).andExpect(status().isNoContent());

		assertThat(followCount()).isZero();
		assertThat(followerCount()).isZero();
	}

	@Test
	void DB에_없는_아티스트의_팔로우_취소는_Apple을_부르지_않고_204() throws Exception {
		unfollow(token).andExpect(status().isNoContent());

		verify(appleMusicClient, never()).getArtist(anyString());
	}

	@Test
	void 팔로우하면_아티스트_상세의_isFollowing과_팔로워_수에_반영된다() throws Exception {
		follow(token).andExpect(status().isNoContent());

		mockMvc.perform(get("/api/artists/{id}", artistId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(jsonPath("$.data.isFollowing").value(true))
			.andExpect(jsonPath("$.data.stats.followerCount").value(1));
	}

	@Test
	void 로그인하지_않으면_401() throws Exception {
		follow(null)
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.data.code").value("UNAUTHORIZED"));
		unfollow(null).andExpect(status().isUnauthorized());
	}

	@Test
	void Apple에_없는_아티스트면_404_Apple_장애면_503() throws Exception {
		given(appleMusicClient.getArtist("none-" + artistId)).willReturn(Optional.empty());
		given(appleMusicClient.getArtist("down-" + artistId)).willThrow(new AppleMusicUnavailableException());

		mockMvc.perform(put("/api/artists/{id}/follow", "none-" + artistId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.data.code").value("ARTIST_NOT_FOUND"));
		mockMvc.perform(put("/api/artists/{id}/follow", "down-" + artistId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isServiceUnavailable());
	}

	/* ========================= 헬퍼 ========================= */

	private ResultActions follow(String token) throws Exception {
		var request = put("/api/artists/{id}/follow", artistId);
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
		return mockMvc.perform(request);
	}

	private ResultActions unfollow(String token) throws Exception {
		var request = delete("/api/artists/{id}/follow", artistId);
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
		return mockMvc.perform(request);
	}

	private int followerCount() {
		return jdbcTemplate.queryForList("""
			SELECT s.follower_count FROM artist_stats s JOIN artists a ON a.id = s.artist_id WHERE a.apple_id = ?
			""", Integer.class, artistId).stream().findFirst().orElse(0);
	}

	private int followCount() {
		return jdbcTemplate.queryForObject("""
			SELECT count(*) FROM artist_follows f JOIN artists a ON a.id = f.artist_id
			WHERE a.apple_id = ? AND f.user_id = ?
			""", Integer.class, artistId, userId);
	}

	private String followSource() {
		return jdbcTemplate.queryForObject("""
			SELECT f.source FROM artist_follows f JOIN artists a ON a.id = f.artist_id
			WHERE a.apple_id = ? AND f.user_id = ?
			""", String.class, artistId, userId);
	}

	private CatalogArtistDetail detail() {
		CatalogAlbum album = new CatalogAlbum("AL" + artistId, "바깥", "온정원", LocalDate.of(2025, 4, 11),
			null, null, null, 10, false, List.of("힙합/랩"), null, null, null);
		return new CatalogArtistDetail(new CatalogArtist(artistId, "온정원", null, null), List.of("힙합/랩"),
			List.of(album), List.of(), List.of(), null);
	}
}
