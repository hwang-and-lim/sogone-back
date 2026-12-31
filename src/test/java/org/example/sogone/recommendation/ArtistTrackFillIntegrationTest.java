package org.example.sogone.recommendation;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.AppleMusicRateLimitException;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.outbox.OutboxProcessor;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 추천 후보를 늘리는 아티스트 인기곡 저장: 온보딩·팔로우 자동 저장, 운영자 기본 곡 채우기 */
class ArtistTrackFillIntegrationTest extends IntegrationTestSupport {
	@MockitoBean
	AppleMusicClient appleMusicClient;
	@Autowired
	OutboxProcessor outboxProcessor;

	private String key;
	private TestUser me;

	@BeforeEach
	void setUp() throws Exception {
		key = UUID.randomUUID().toString().substring(0, 8);
		me = newUser();
		jdbcTemplate.update("DELETE FROM outbox_events WHERE published_at IS NULL");   // 다른 테스트가 남긴 이벤트
		// 인기곡 20곡, 첫 곡은 판매 중지. 인기곡 응답에는 앨범이 없다
		given(appleMusicClient.getArtist(anyString())).willAnswer(inv -> {
			String id = inv.getArgument(0);
			return Optional.of(new CatalogArtistDetail(new CatalogArtist(id, "가수 " + id, null, null), List.of(), List.of(),
				IntStream.range(0, 20).mapToObj(i -> track(id + "-T" + i, id, i > 0, false)).toList(), List.of(), null));
		});
		given(appleMusicClient.getTrack(anyString()))
			.willAnswer(inv -> Optional.of(track(inv.getArgument(0), "ETC-" + key, true, true)));
		given(appleMusicClient.getTracks(anyList())).willAnswer(inv -> inv.<List<String>>getArgument(0).stream()
			.map(id -> track(id, id.substring(0, id.lastIndexOf("-T")), true, true)).toList());
	}

	@Test
	void 온보딩을_마치면_고른_아티스트의_인기곡_10곡이_저장되고_추천_후보가_된다() throws Exception {
		String artist = "ON-" + key;
		onboard(artist);
		assertThat(savedTracks(artist)).isEmpty();   // 응답을 기다리게 하지 않는다

		outboxProcessor.processBatch();

		List<String> expected = IntStream.rangeClosed(1, 10).mapToObj(i -> artist + "-T" + i).toList();   // 판매 중지 곡 제외
		assertThat(savedTracks(artist)).containsExactlyInAnyOrderElementsOf(expected);
		assertThat(candidates()).containsAll(expected);
		then(appleMusicClient).should(times(1)).getTracks(anyList());   // 10곡을 한 번에
	}

	@Test
	void 새로_팔로우할_때만_인기곡을_저장하고_이미_있는_곡은_다시_받지_않는다() throws Exception {
		String artist = "FO-" + key;
		onboard("ON-" + key);
		outboxProcessor.processBatch();
		mockMvc.perform(put("/api/tracks/{id}/rating", artist + "-T1").header(HttpHeaders.AUTHORIZATION, me.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"score\":6}")).andExpect(status().isOk());

		follow(artist);
		follow(artist);
		assertThat(pending(artist)).isEqualTo(1);
		outboxProcessor.processBatch();

		assertThat(savedTracks(artist)).hasSize(10);
		then(appleMusicClient).should().getTracks(IntStream.rangeClosed(2, 10).mapToObj(i -> artist + "-T" + i).toList());
		assertThat(candidates()).contains(artist + "-T2").doesNotContain(artist + "-T1");   // 평가한 곡은 빠진다
	}

	@Test
	void Apple_호출이_실패하면_나중에_다시_시도한다() throws Exception {
		String artist = "RE-" + key;
		willThrow(new AppleMusicRateLimitException()).given(appleMusicClient).getTracks(anyList());
		follow(artist);

		outboxProcessor.processBatch();

		assertThat(jdbcTemplate.queryForMap("""
			SELECT retry_count, published_at IS NULL AND failed_at IS NULL AND next_attempt_at > now() AS waiting
			FROM outbox_events WHERE aggregate_id = ?""", artist))
			.containsEntry("retry_count", 1).containsEntry("waiting", true);
	}

	@Test
	void 운영자는_온보딩과_팔로우_아티스트의_곡을_간격을_두고_채운다() throws Exception {
		String followed = "AF-" + key, listed = "AL-" + key, hidden = "AH-" + key;
		onboard(followed);
		jdbcTemplate.update("DELETE FROM outbox_events WHERE published_at IS NULL");
		onboardingArtist(listed, true);
		onboardingArtist(hidden, false);

		var result = mockMvc.perform(post("/api/admin/artists/fill-tracks")
			.header(HttpHeaders.AUTHORIZATION, newAdmin().bearer()));
		result.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.artists").value(countEvents("ArtistTracksRequested")))
			.andExpect(jsonPath("$.data.users").value(countEvents("CandidatesRequested")))
			.andExpect(jsonPath("$.data.estimatedMinutes").isNumber());

		assertThat(limit(followed)).isEqualTo(10);
		assertThat(limit(listed)).isEqualTo(5);
		assertThat(pending(hidden)).isZero();
		// 3초 간격이라 한꺼번에 처리되지 않고, 추천 계산은 모든 아티스트 뒤에 한다
		assertThat(jdbcTemplate.queryForObject("""
			SELECT count(DISTINCT next_attempt_at) = count(*) AND max(next_attempt_at) <
			       (SELECT min(next_attempt_at) FROM outbox_events WHERE event_type = 'CandidatesRequested' AND published_at IS NULL)
			FROM outbox_events WHERE event_type = 'ArtistTracksRequested' AND published_at IS NULL""", Boolean.class)).isTrue();

		jdbcTemplate.update("DELETE FROM outbox_events WHERE published_at IS NULL AND aggregate_id NOT IN (?, ?, ?)",
			followed, listed, me.id().toString());
		jdbcTemplate.update("UPDATE outbox_events SET next_attempt_at = now() WHERE published_at IS NULL");
		outboxProcessor.processBatch();

		assertThat(savedTracks(listed)).hasSize(5);
		assertThat(candidates()).contains(followed + "-T1");
	}

	@Test
	void 운영자만_실행할_수_있다() throws Exception {
		mockMvc.perform(post("/api/admin/artists/fill-tracks")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/admin/artists/fill-tracks").header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isForbidden());
		assertThat(countEvents("ArtistTracksRequested")).isZero();
	}

	/* ========================= 헬퍼 ========================= */

	private void onboard(String artist) throws Exception {
		List<Long> genres = IntStream.range(0, 3).mapToObj(i -> jdbcTemplate.queryForObject(
			"INSERT INTO genres (name, slug, sort_order) VALUES (?, ?, 1) RETURNING id", Long.class,
			"채우기" + i + key, "fill-" + i + "-" + key)).toList();
		var favorites = IntStream.range(0, 3)
			.mapToObj(i -> Map.of("appleId", "FAV" + i + "-" + key, "source", "ONBOARDING_SEARCH")).toList();
		mockMvc.perform(post("/api/onboarding/complete").header(HttpHeaders.AUTHORIZATION, me.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(
				Map.of("genreIds", genres, "artistAppleIds", List.of(artist), "favoriteTracks", favorites))))
			.andExpect(status().isOk());
	}

	private void follow(String artist) throws Exception {
		mockMvc.perform(put("/api/artists/{id}/follow", artist).header(HttpHeaders.AUTHORIZATION, me.bearer()))
			.andExpect(status().isNoContent());
	}

	private void onboardingArtist(String appleId, boolean active) {
		jdbcTemplate.update("""
			WITH a AS (INSERT INTO artists (apple_id, name, primary_genre_id, synced_at)
			           SELECT ?, ?, id, now() FROM genres WHERE slug = 'jazz' RETURNING id, primary_genre_id)
			INSERT INTO onboarding_artists (genre_id, artist_id, sort_order, is_active)
			SELECT a.primary_genre_id, a.id, 99, ? FROM a""", appleId, "가수 " + appleId, active);
	}

	private List<String> savedTracks(String artist) {
		return jdbcTemplate.queryForList("SELECT apple_id FROM tracks WHERE apple_id LIKE ?", String.class, artist + "-T%");
	}

	private List<String> candidates() {
		return jdbcTemplate.queryForList("""
			SELECT t.apple_id FROM recommendation_candidates c JOIN tracks t ON t.id = c.track_id WHERE c.user_id = ?""",
			String.class, me.id());
	}

	private int pending(String artist) {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND published_at IS NULL",
			Integer.class, artist);
	}

	private int countEvents(String type) {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM outbox_events WHERE event_type = ? AND published_at IS NULL",
			Integer.class, type);
	}

	private int limit(String artist) {
		return jdbcTemplate.queryForObject("""
			SELECT (payload->>'limit')::int FROM outbox_events WHERE aggregate_id = ? AND published_at IS NULL""",
			Integer.class, artist);
	}

	private CatalogTrack track(String id, String artistId, boolean available, boolean withAlbum) {
		CatalogAlbum album = withAlbum ? new CatalogAlbum("AL-" + id, "앨범", "가수", LocalDate.of(2025, 1, 1), null, null,
			null, 1, true, List.of(), null, null, null) : null;
		return new CatalogTrack(id, null, "곡 " + id, "가수", "앨범", 1L, LocalDate.of(2025, 1, 1), null, null, 1, 1,
			List.of(), null, null, null, null, available, album, List.of(new CatalogArtist(artistId, "가수", null, null)));
	}
}
