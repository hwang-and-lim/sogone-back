package org.example.sogone.music;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.AppleMusicRateLimitException;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogAlbumDetail;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.external.appleMusic.resilience.AppleMusicUnavailableException;
import org.example.sogone.music.dto.AlbumResponse;
import org.example.sogone.music.dto.ArtistResponse;
import org.example.sogone.music.dto.TrackResponse;
import org.example.sogone.music.service.AlbumService;
import org.example.sogone.music.service.ArtistService;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.music.service.TrackService;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Apple 장애(429·서킷 열림·타임아웃) 시 DB 정보로 partial 응답하는지 확인 (실제 PostgreSQL).
 * - 완전한 데이터: Apple을 부르지 않고 partial = false
 * - 불완전한 데이터 + Apple 장애: DB 정보로 partial = true
 * - DB에 없음 + Apple 장애: 503 EXTERNAL_API_UNAVAILABLE
 */
class AppleFallbackIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	@Autowired
	TrackService trackService;

	@Autowired
	AlbumService albumService;

	@Autowired
	ArtistService artistService;

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String albumId;
	private String artistId;
	private String trackId;

	@BeforeEach
	void setUp() {
		long seed = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		albumId = "FA" + seed;
		artistId = "FR" + seed;
		trackId = "FT" + seed;
	}

	/* ========================= 곡 ========================= */

	@Test
	void 완전한_곡은_Apple을_부르지_않고_partial_false() {
		catalogUpsertService.trackUpsert(trackFromSongApi());

		TrackResponse response = trackService.getTrack(trackId, null);

		assertThat(response.partial()).isFalse();
		verify(appleMusicClient, never()).getTrack(anyString());
	}

	@Test
	void 아티스트가_빈_곡은_Apple이_429면_DB_정보로_partial_응답한다() {
		// 앨범 상세로만 저장된 수록곡 → track_artists가 비어 있어 Apple 보충이 필요한 상태
		catalogUpsertService.albumUpsert(albumDetail());
		given(appleMusicClient.getTrack(trackId)).willThrow(new AppleMusicRateLimitException());

		TrackResponse response = trackService.getTrack(trackId, null);

		assertThat(response.partial()).isTrue();
		assertThat(response.title()).isEqualTo("장애 테스트 곡");
		assertThat(response.artists()).isEmpty();
	}

	@Test
	void DB에_없는_곡은_Apple_장애면_503() {
		given(appleMusicClient.getTrack(trackId)).willThrow(new AppleMusicUnavailableException());

		assertThatThrownBy(() -> trackService.getTrack(trackId, null))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.EXTERNAL_API_UNAVAILABLE);
	}

	@Test
	void Apple이_정상이면_보충한_뒤_partial_false() {
		catalogUpsertService.albumUpsert(albumDetail());
		given(appleMusicClient.getTrack(trackId)).willReturn(java.util.Optional.of(trackFromSongApi()));

		TrackResponse response = trackService.getTrack(trackId, null);

		assertThat(response.partial()).isFalse();
		assertThat(response.artists()).isNotEmpty();
	}

	/* ========================= 앨범 ========================= */

	@Test
	void 곡_조회로만_저장된_앨범은_서킷이_열려_있으면_DB_정보로_partial_응답한다() {
		catalogUpsertService.trackUpsert(trackFromSongApi());   // 앨범은 상세 동기화 전 상태
		given(appleMusicClient.getAlbum(albumId)).willThrow(new AppleMusicUnavailableException());

		AlbumResponse response = albumService.getAlbum(albumId, null);

		assertThat(response.partial()).isTrue();
		assertThat(response.tracks()).hasSize(1);
	}

	@Test
	void DB에_없는_앨범은_Apple_장애면_503() {
		given(appleMusicClient.getAlbum(albumId)).willThrow(new AppleMusicRateLimitException());

		assertThatThrownBy(() -> albumService.getAlbum(albumId, null))
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.EXTERNAL_API_UNAVAILABLE);
	}

	/* ========================= 아티스트 ========================= */

	@Test
	void 곡_조회로만_저장된_아티스트는_Apple_장애면_DB_정보로_partial_응답한다() {
		catalogUpsertService.trackUpsert(trackFromSongApi());
		given(appleMusicClient.getArtist(artistId)).willThrow(new AppleMusicRateLimitException());

		ArtistResponse response = artistService.getArtist(artistId, null);

		assertThat(response.partial()).isTrue();
		assertThat(response.name()).isEqualTo("장애 테스트 가수");
		assertThat(response.artworkUrl()).isNull();
	}

	@Test
	void Apple이_없다고_하면_partial이_아니라_404() {
		catalogUpsertService.trackUpsert(trackFromSongApi());
		given(appleMusicClient.getArtist(artistId)).willReturn(java.util.Optional.empty());

		assertThatThrownBy(() -> artistService.getArtist(artistId, null))
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.ARTIST_NOT_FOUND);
	}

	/* ========================= 픽스처 ========================= */

	private CatalogAlbum album() {
		return new CatalogAlbum(albumId, "장애 테스트 앨범", "장애 테스트 가수", LocalDate.of(2025, 1, 1),
			null, null, null, 1, true, List.of("K-Pop"), null, null, null);
	}

	/** 곡 상세 조회 응답 모양: 앨범·아티스트 포함 */
	private CatalogTrack trackFromSongApi() {
		return new CatalogTrack(trackId, null, "장애 테스트 곡", "장애 테스트 가수", "장애 테스트 앨범", 180_000L,
			LocalDate.of(2025, 1, 1), null, null, 1, 1, List.of("K-Pop"), null, null, null, null, true,
			album(), List.of(new CatalogArtist(artistId, "장애 테스트 가수", null, null)));
	}

	/** 앨범 상세 조회 응답 모양: 수록곡의 album·artists는 비어 있음 */
	private CatalogAlbumDetail albumDetail() {
		CatalogTrack albumTrack = new CatalogTrack(trackId, null, "장애 테스트 곡", "장애 테스트 가수", "장애 테스트 앨범",
			180_000L, LocalDate.of(2025, 1, 1), null, null, 1, 1, List.of("K-Pop"), null, null, null, null, true,
			null, List.of());
		return new CatalogAlbumDetail(album(), List.of(new CatalogArtist(artistId, "장애 테스트 가수", null, null)),
			List.of(albumTrack));
	}
}
