package org.example.sogone.music;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogAlbumDetail;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.dto.AlbumResponse;
import org.example.sogone.music.dto.AlbumTrackItem;
import org.example.sogone.music.dto.ArtistResponse;
import org.example.sogone.music.dto.ArtistSummary;
import org.example.sogone.music.dto.TrackResponse;
import org.example.sogone.music.service.AlbumService;
import org.example.sogone.music.service.ArtistService;
import org.example.sogone.music.service.TrackService;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 앨범·아티스트 상세 조회 흐름 통합 테스트 (실제 PostgreSQL + V1~V3 마이그레이션).
 * 핵심: 곡 상세 조회로 "일부만" 저장된 앨범·아티스트는 상세 조회 때 Apple에서 보충되고,
 *      상세로 저장된 뒤에는 DB에서 응답한다 (detail_synced_at).
 * Apple API는 AppleMusicClient mock으로 고정하고, Apple id는 테스트마다 무작위로 만들어 데이터 충돌을 막는다.
 */
class AlbumArtistDetailIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	@Autowired
	TrackService trackService;

	@Autowired
	AlbumService albumService;

	@Autowired
	ArtistService artistService;

	private String albumId;
	private String mainArtistId;
	private String featArtistId;
	private String track1Id;
	private String track2Id;

	@BeforeEach
	void setUp() {
		long seed = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		albumId = "AL" + seed;
		mainArtistId = "AR" + seed;
		featArtistId = "FT" + seed;
		track1Id = "T1" + seed;
		track2Id = "T2" + seed;
	}

	/* ========================= 앨범 ========================= */

	@Test
	void 앨범_상세는_Apple에서_가져와_수록곡과_앨범_아티스트를_저장하고_응답한다() {
		given(appleMusicClient.getAlbum(albumId)).willReturn(Optional.of(albumDetail()));

		AlbumResponse response = albumService.getAlbum(albumId, null);

		assertThat(response.appleId()).isEqualTo(albumId);
		assertThat(response.artists()).extracting(ArtistSummary::name).containsExactly("메인 가수");
		assertThat(response.artists()).extracting(ArtistSummary::appleId).containsExactly(mainArtistId);
		// 디스크·트랙 번호 순
		assertThat(response.tracks()).extracting(AlbumTrackItem::appleId).containsExactly(track1Id, track2Id);
	}

	@Test
	void 앨범_상세를_두_번_조회하면_두_번째는_DB에서_응답한다() {
		given(appleMusicClient.getAlbum(albumId)).willReturn(Optional.of(albumDetail()));

		AlbumResponse first = albumService.getAlbum(albumId, null);
		AlbumResponse second = albumService.getAlbum(albumId, null);

		assertThat(second).isEqualTo(first);
		verify(appleMusicClient, times(1)).getAlbum(albumId);
	}

	@Test
	void 곡_조회로_일부만_저장된_앨범은_앨범_상세_조회_때_Apple에서_보충된다() {
		// 곡 상세 조회 → 앨범은 수록곡 1개 + 앨범 아티스트에 피처링까지 들어간 상태로 저장됨
		given(appleMusicClient.getTrack(track2Id)).willReturn(Optional.of(trackWithFeat()));
		trackService.getTrack(track2Id, null);

		given(appleMusicClient.getAlbum(albumId)).willReturn(Optional.of(albumDetail()));
		AlbumResponse response = albumService.getAlbum(albumId, null);

		verify(appleMusicClient, times(1)).getAlbum(albumId);
		assertThat(response.tracks()).hasSize(2);
		// 피처링 가수는 앨범 아티스트에서 빠지고 정확한 값으로 교체된다
		assertThat(response.artists()).extracting(ArtistSummary::name).containsExactly("메인 가수");
	}

	@Test
	void 앨범_상세로만_저장된_수록곡은_곡_상세_조회_때_Apple에서_아티스트를_보충한다() {
		given(appleMusicClient.getAlbum(albumId)).willReturn(Optional.of(albumDetail()));
		albumService.getAlbum(albumId, null);

		given(appleMusicClient.getTrack(track2Id)).willReturn(Optional.of(trackWithFeat()));
		TrackResponse track = trackService.getTrack(track2Id, null);

		verify(appleMusicClient, times(1)).getTrack(track2Id);
		assertThat(track.artists()).extracting("name").containsExactly("메인 가수", "피처링 가수");
		assertThat(track.artists()).extracting(ArtistSummary::appleId).containsExactly(mainArtistId, featArtistId);
	}

	/* ========================= 아티스트 ========================= */

	@Test
	void 곡_조회로_저장된_이미지_없는_아티스트는_상세_조회_때_Apple에서_보충된다() {
		// 곡 include로 온 아티스트는 이미지가 없다
		given(appleMusicClient.getTrack(track2Id)).willReturn(Optional.of(trackWithFeat()));
		trackService.getTrack(track2Id, null);

		given(appleMusicClient.getArtist(mainArtistId)).willReturn(Optional.of(artistDetail()));
		ArtistResponse response = artistService.getArtist(mainArtistId, null);

		verify(appleMusicClient, times(1)).getArtist(mainArtistId);
		assertThat(response.artworkUrl()).isEqualTo("https://example.com/artist/{w}x{h}.jpg");
		assertThat(response.genres()).extracting("slug").containsExactly("hip-hop");
		assertThat(response.albums()).extracting("appleId").contains(albumId);
	}

	@Test
	void 아티스트_상세를_두_번_조회해도_저장은_한_번만_하고_같은_응답을_준다() {
		// 인기곡 등은 DB에 다 담기지 않아 매번 Apple 뷰를 쓴다 (실제로는 Redis 12시간 캐시라 Apple 재호출 없음)
		given(appleMusicClient.getArtist(mainArtistId)).willReturn(Optional.of(artistDetail()));

		ArtistResponse first = artistService.getArtist(mainArtistId, null);
		java.time.Instant syncedAt = jdbcTemplate.queryForObject(
			"SELECT detail_synced_at FROM artists WHERE apple_id = ?", java.sql.Timestamp.class, mainArtistId).toInstant();
		ArtistResponse second = artistService.getArtist(mainArtistId, null);

		assertThat(second).isEqualTo(first);
		assertThat(jdbcTemplate.queryForObject(
			"SELECT detail_synced_at FROM artists WHERE apple_id = ?", java.sql.Timestamp.class, mainArtistId).toInstant())
			.isEqualTo(syncedAt);   // 두 번째는 upsert하지 않음
	}

	@Test
	void 아티스트_상세는_기존_앨범_아티스트_뒤에_추가되고_기존_연결은_유지된다() {
		// 앨범 상세로 메인 가수가 position 0으로 연결된 상태
		given(appleMusicClient.getAlbum(albumId)).willReturn(Optional.of(albumDetail()));
		albumService.getAlbum(albumId, null);

		// 피처링 가수의 상세 조회 → 같은 앨범이 앨범 목록에 포함
		given(appleMusicClient.getArtist(featArtistId)).willReturn(Optional.of(featArtistDetail()));
		artistService.getArtist(featArtistId, null);

		List<Integer> positions = jdbcTemplate.queryForList("""
			SELECT aa.position FROM album_artists aa
			JOIN albums al ON al.id = aa.album_id
			JOIN artists ar ON ar.id = aa.artist_id
			WHERE al.apple_id = ? ORDER BY aa.position
			""", Integer.class, albumId);
		assertThat(positions).containsExactly(0, 1);
	}

	@Test
	void Apple에_없는_앨범과_아티스트는_404다() {
		given(appleMusicClient.getAlbum(anyString())).willReturn(Optional.empty());
		given(appleMusicClient.getArtist(anyString())).willReturn(Optional.empty());

		assertThatThrownBy(() -> albumService.getAlbum(albumId, null))
			.hasFieldOrPropertyWithValue("errorCode", org.example.sogone.exception.ErrorCode.ALBUM_NOT_FOUND);
		assertThatThrownBy(() -> artistService.getArtist(mainArtistId, null))
			.hasFieldOrPropertyWithValue("errorCode", org.example.sogone.exception.ErrorCode.ARTIST_NOT_FOUND);
	}

	/* ========================= 픽스처 ========================= */

	private CatalogAlbum album() {
		return new CatalogAlbum(
			albumId, "테스트 앨범", "메인 가수", LocalDate.of(2025, 4, 11),
			"레이블", "℗ 2025", null, 2, false, List.of("K-Pop"),
			null, "https://example.com/album/{w}x{h}.jpg", "2b2d42");
	}

	private CatalogArtist mainArtist(String artworkUrl) {
		return new CatalogArtist(mainArtistId, "메인 가수", artworkUrl, null);
	}

	/** 앨범 include로 온 수록곡: album은 null, artists는 빈 리스트 */
	private CatalogTrack albumTrack(String id, String title, int trackNumber) {
		return new CatalogTrack(
			id, null, title, "메인 가수", "테스트 앨범", 200_000L, LocalDate.of(2025, 4, 11),
			null, null, 1, trackNumber, List.of("K-Pop"), null, null, null, null, true,
			null, List.of());
	}

	private CatalogAlbumDetail albumDetail() {
		// 일부러 역순으로 넣어 정렬(트랙 번호 순)을 확인
		return new CatalogAlbumDetail(
			album(),
			List.of(mainArtist(null)),
			List.of(albumTrack(track2Id, "두 번째 곡", 2), albumTrack(track1Id, "첫 번째 곡", 1)));
	}

	/** 곡 상세 조회 응답: 피처링이 있는 2번 트랙 (아티스트 이미지 없음) */
	private CatalogTrack trackWithFeat() {
		return new CatalogTrack(
			track2Id, null, "두 번째 곡", "메인 가수 (Feat. 피처링 가수)", "테스트 앨범", 200_000L,
			LocalDate.of(2025, 4, 11), null, null, 1, 2, List.of("K-Pop"), null, null, null, null, true,
			album(),
			List.of(mainArtist(null), new CatalogArtist(featArtistId, "피처링 가수", null, null)));
	}

	private CatalogArtistDetail artistDetail() {
		return new CatalogArtistDetail(
			mainArtist("https://example.com/artist/{w}x{h}.jpg"),
			List.of("힙합/랩"),
			List.of(album()), List.of(), List.of(), null);
	}

	private CatalogArtistDetail featArtistDetail() {
		return new CatalogArtistDetail(
			new CatalogArtist(featArtistId, "피처링 가수", "https://example.com/feat/{w}x{h}.jpg", null),
			List.of("힙합/랩"),
			List.of(album()), List.of(), List.of(), null);
	}
}
