package org.example.sogone.music;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import org.assertj.core.api.Assertions;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.AppleMusicRateLimitException;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogAlbumPage;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.external.appleMusic.resilience.AppleMusicUnavailableException;
import org.example.sogone.music.dto.AlbumsCursor;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 아티스트 상세 API (GET /api/artists/{appleId}, GET /api/artists/{appleId}/albums) 통합 테스트.
 * - 인기곡·앨범·비슷한 아티스트(Apple 뷰) + DB 별점·통계·팔로우
 * - 비슷한 아티스트 저장, 디스코그래피 cursor, Apple 장애 시 DB 정보로 partial
 */
class ArtistDetailApiIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String artistId;
	private String albumId;
	private String topTrack1;
	private String topTrack2;
	private String similar1;
	private String similar2;

	@BeforeEach
	void setUp() {
		long seed = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		artistId = "AR" + seed;
		albumId = "AL" + seed;
		topTrack1 = "T1" + seed;
		topTrack2 = "T2" + seed;
		similar1 = "S1" + seed;
		similar2 = "S2" + seed;
	}

	@Test
	void 비로그인_조회는_Apple_뷰와_DB_정보를_합쳐_응답한다() throws Exception {
		given(appleMusicClient.getArtist(artistId)).willReturn(Optional.of(detail()));

		getArtist(null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.name").value("온정원"))
			.andExpect(jsonPath("$.data.genres[0].slug").value("hip-hop"))
			.andExpect(jsonPath("$.data.stats.followerCount").value(0))
			.andExpect(jsonPath("$.data.stats.rating.average").value(nullValue()))
			.andExpect(jsonPath("$.data.isFollowing").value(false))
			.andExpect(jsonPath("$.data.topTracks[*].track.appleId").value(contains(topTrack1, topTrack2)))
			.andExpect(jsonPath("$.data.topTracks[0].track.albumTitle").value("바깥"))
			// DB에 없는 곡은 별점 null
			.andExpect(jsonPath("$.data.topTracks[0].rating").value(nullValue()))
			.andExpect(jsonPath("$.data.topTracks[0].myScore").value(nullValue()))
			// 앨범은 저장되므로 빈 별점
			.andExpect(jsonPath("$.data.albums[0].appleId").value(albumId))
			.andExpect(jsonPath("$.data.albums[0].isSingle").value(false))
			.andExpect(jsonPath("$.data.albums[0].rating.count").value(0))
			.andExpect(jsonPath("$.data.albumsNextCursor").value(AlbumsCursor.encode(25)))
			.andExpect(jsonPath("$.data.similarArtists[*].appleId").value(contains(similar1, similar2)))
			.andExpect(jsonPath("$.data.partial").value(false));
	}

	@Test
	void 비슷한_아티스트는_APPLE_출처로_순서대로_점수를_매겨_저장한다() throws Exception {
		given(appleMusicClient.getArtist(artistId)).willReturn(Optional.of(detail()));

		getArtist(null).andExpect(status().isOk());

		List<String> similarOrder = jdbcTemplate.queryForList("""
			SELECT s.apple_id FROM similar_artists sa
			JOIN artists a ON a.id = sa.artist_id
			JOIN artists s ON s.id = sa.similar_artist_id
			WHERE a.apple_id = ? AND sa.source = 'APPLE'
			ORDER BY sa.similarity DESC
			""", String.class, artistId);
		Assertions.assertThat(similarOrder).containsExactly(similar1, similar2);
	}

	@Test
	void DB에_있는_인기곡은_별점과_내_별점이_붙는다() throws Exception {
		String email = uniqueEmail();
		String token = data(signup(email, "IOS")).path("accessToken").asString();
		Long userId = jdbcTemplate.queryForObject(
			"SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, email);
		// 1번 인기곡을 곡 상세로 먼저 저장 + 별점 10, 8 → 4.5 / 내 별점 8
		catalogUpsertService.trackUpsert(savedTrack(topTrack1));
		jdbcTemplate.update("""
			INSERT INTO track_stats (track_id, rating_count, rating_sum) SELECT id, 2, 18 FROM tracks WHERE apple_id = ?
			""", topTrack1);
		jdbcTemplate.update("""
			INSERT INTO track_ratings (user_id, track_id, score) SELECT ?, id, 8 FROM tracks WHERE apple_id = ?
			""", userId, topTrack1);
		given(appleMusicClient.getArtist(artistId)).willReturn(Optional.of(detail()));

		getArtist(token)
			.andExpect(jsonPath("$.data.topTracks[0].rating.average").value(4.5))
			.andExpect(jsonPath("$.data.topTracks[0].rating.count").value(2))
			.andExpect(jsonPath("$.data.topTracks[0].myScore").value(8))
			.andExpect(jsonPath("$.data.topTracks[1].rating").value(nullValue()));
	}

	@Test
	void 팔로우_여부와_아티스트_통계가_온다() throws Exception {
		String email = uniqueEmail();
		String token = data(signup(email, "IOS")).path("accessToken").asString();
		Long userId = jdbcTemplate.queryForObject(
			"SELECT user_id FROM user_auth_providers WHERE email = ?", Long.class, email);
		given(appleMusicClient.getArtist(artistId)).willReturn(Optional.of(detail()));
		getArtist(token).andExpect(jsonPath("$.data.isFollowing").value(false));   // 저장

		jdbcTemplate.update("""
			INSERT INTO artist_follows (user_id, artist_id, source) SELECT ?, id, 'ARTIST_PAGE' FROM artists WHERE apple_id = ?
			""", userId, artistId);
		jdbcTemplate.update("""
			INSERT INTO artist_stats (artist_id, follower_count, rating_count, rating_sum)
			SELECT id, 120, 10, 82 FROM artists WHERE apple_id = ?
			""", artistId);

		getArtist(token)
			.andExpect(jsonPath("$.data.isFollowing").value(true))
			.andExpect(jsonPath("$.data.stats.followerCount").value(120))
			.andExpect(jsonPath("$.data.stats.rating.average").value(4.1))
			.andExpect(jsonPath("$.data.stats.rating.count").value(10));
		getArtist(null).andExpect(jsonPath("$.data.isFollowing").value(false));
	}

	@Test
	void Apple_장애면_DB에_저장된_정보로_partial_응답한다() throws Exception {
		given(appleMusicClient.getArtist(artistId)).willReturn(Optional.of(detail()));
		getArtist(null).andExpect(status().isOk());   // 아티스트·앨범·비슷한 아티스트 저장
		catalogUpsertService.trackUpsert(savedTrack(topTrack1));

		given(appleMusicClient.getArtist(artistId)).willThrow(new AppleMusicRateLimitException());

		getArtist(null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.partial").value(true))
			.andExpect(jsonPath("$.data.albums[*].appleId").value(hasItem(albumId)))
			.andExpect(jsonPath("$.data.topTracks", hasSize(1)))   // DB에 저장된 곡만
			.andExpect(jsonPath("$.data.topTracks[0].track.appleId").value(topTrack1))
			.andExpect(jsonPath("$.data.similarArtists[*].appleId").value(contains(similar1, similar2)))
			.andExpect(jsonPath("$.data.albumsNextCursor").value(nullValue()));
	}

	@Test
	void DB에도_없고_Apple도_장애면_503() throws Exception {
		given(appleMusicClient.getArtist(artistId)).willThrow(new AppleMusicUnavailableException());

		getArtist(null)
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.data.code").value("EXTERNAL_API_UNAVAILABLE"));
	}

	/* ========================= 디스코그래피 ========================= */

	@Test
	void 디스코그래피_더보기는_cursor의_offset으로_다음_페이지를_준다() throws Exception {
		given(appleMusicClient.getArtistAlbums(artistId, 25)).willReturn(new CatalogAlbumPage(
			List.of(album("P2" + artistId, "두 번째 페이지")), 50));

		mockMvc.perform(get("/api/artists/{id}/albums", artistId).param("cursor", AlbumsCursor.encode(25)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.albums[0].title").value("두 번째 페이지"))
			.andExpect(jsonPath("$.data.albums[0].rating").value(nullValue()))   // DB에 없는 앨범
			.andExpect(jsonPath("$.data.nextCursor").value(AlbumsCursor.encode(50)));
	}

	@Test
	void 마지막_페이지면_nextCursor가_null이고_cursor가_없으면_첫_페이지() throws Exception {
		given(appleMusicClient.getArtistAlbums(artistId, 0)).willReturn(new CatalogAlbumPage(
			List.of(album(albumId, "첫 페이지")), null));

		mockMvc.perform(get("/api/artists/{id}/albums", artistId))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.albums[0].title").value("첫 페이지"))
			.andExpect(jsonPath("$.data.nextCursor").value(nullValue()));
	}

	@Test
	void 잘못된_cursor는_400() throws Exception {
		mockMvc.perform(get("/api/artists/{id}/albums", artistId).param("cursor", "broken!!"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.data.code").value("INVALID_INPUT"));
	}

	/* ========================= 픽스처 ========================= */

	private ResultActions getArtist(String token) throws Exception {
		var request = get("/api/artists/{appleId}", artistId);
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
		return mockMvc.perform(request);
	}

	private CatalogArtist artist() {
		return new CatalogArtist(artistId, "온정원", "https://example.com/{w}x{h}.jpg", null);
	}

	private CatalogAlbum album(String id, String title) {
		return new CatalogAlbum(id, title, "온정원", LocalDate.of(2025, 4, 11), null, null, null, 10, false,
			List.of("힙합/랩"), null, null, null);
	}

	/** Apple 뷰의 인기곡: 앨범 id·아티스트 관계 없이 이름만 있다 */
	private CatalogTrack topTrack(String id, String title) {
		return new CatalogTrack(id, null, title, "온정원", "바깥", 200_000L, LocalDate.of(2025, 4, 11), null, null,
			1, 1, List.of("힙합/랩"), null, "https://audio/" + id + ".m4a", null, null, true, null, List.of());
	}

	/** 곡 상세로 저장할 때의 모양 (앨범·아티스트 포함) */
	private CatalogTrack savedTrack(String id) {
		return new CatalogTrack(id, null, "인기곡 1", "온정원", "바깥", 200_000L, LocalDate.of(2025, 4, 11), null, null,
			1, 1, List.of("힙합/랩"), null, null, null, null, true, album(albumId, "바깥"), List.of(artist()));
	}

	private CatalogArtistDetail detail() {
		return new CatalogArtistDetail(
			artist(),
			List.of("힙합/랩"),
			List.of(album(albumId, "바깥")),
			List.of(topTrack(topTrack1, "인기곡 1"), topTrack(topTrack2, "인기곡 2")),
			List.of(new CatalogArtist(similar1, "비슷한 가수 1", null, null),
				new CatalogArtist(similar2, "비슷한 가수 2", null, null)),
			25);
	}
}
