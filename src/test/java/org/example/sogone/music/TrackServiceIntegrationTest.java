package org.example.sogone.music;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.dto.GenreResponse;
import org.example.sogone.music.dto.TrackResponse;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.music.service.TrackService;
import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 곡 상세 조회 흐름 통합 테스트 (실제 PostgreSQL + V1/V2 마이그레이션).
 * - DB에 없으면 Apple 호출 → upsert → DB에서 다시 조회해 응답
 * - DB에 있으면 Apple을 호출하지 않는다
 * Apple API는 실제로 부르지 않도록 AppleMusicClient만 mock으로 바꾼다.
 * 테스트끼리 같은 DB를 쓰므로 Apple id를 테스트마다 무작위로 만들어 데이터가 겹치지 않게 한다.
 */
class TrackServiceIntegrationTest extends IntegrationTestSupport {

	@MockitoBean
	AppleMusicClient appleMusicClient;

	@Autowired
	TrackService trackService;

	@Autowired
	CatalogUpsertService catalogUpsertService;

	private String trackId;
	private String albumId;
	private String artistId;
	private String featArtistId;

	@BeforeEach
	void setUp() {
		long seed = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
		trackId = String.valueOf(seed);
		albumId = "AL" + seed;
		artistId = "AR" + seed;
		featArtistId = "FT" + seed;
	}

	@Test
	void DB에_없는_곡은_Apple에서_가져와_저장하고_응답한다() {
		given(appleMusicClient.getTrack(trackId)).willReturn(Optional.of(catalogTrack(List.of("K-Pop", "음악"))));

		TrackResponse response = trackService.getTrack(trackId, null);

		assertThat(response.id()).isNotNull();
		assertThat(response.appleId()).isEqualTo(trackId);
		assertThat(response.title()).isEqualTo("테스트 곡");
		assertThat(response.durationMs()).isEqualTo(215_000);
		assertThat(response.album().appleId()).isEqualTo(albumId);
		// position 순서 유지: 메인 → 피처링
		assertThat(response.artists()).extracting("name").containsExactly("메인 가수", "피처링 가수");
		// "음악"(34)은 매핑이 없어 빠지고 K-Pop만 대표 장르로 저장
		assertThat(response.genres())
			.extracting(GenreResponse::slug, GenreResponse::primary)
			.containsExactly(tuple("k-pop", true));

		assertThat(countByAppleId("tracks", trackId)).isEqualTo(1);
		assertThat(countByAppleId("albums", albumId)).isEqualTo(1);
		assertThat(countByAppleId("artists", artistId)).isEqualTo(1);
	}

	@Test
	void 두_번째_조회는_DB에서_응답하고_Apple을_다시_호출하지_않는다() {
		given(appleMusicClient.getTrack(trackId)).willReturn(Optional.of(catalogTrack(List.of("K-Pop"))));

		TrackResponse first = trackService.getTrack(trackId, null);
		TrackResponse second = trackService.getTrack(trackId, null);

		assertThat(second).isEqualTo(first);
		verify(appleMusicClient, times(1)).getTrack(trackId);
	}

	@Test
	void 매핑되지_않는_장르만_있으면_기타_장르로_저장된다() {
		given(appleMusicClient.getTrack(trackId)).willReturn(Optional.of(catalogTrack(List.of("음악", "없는 장르"))));

		TrackResponse response = trackService.getTrack(trackId, null);

		assertThat(response.genres())
			.extracting(GenreResponse::slug, GenreResponse::primary)
			.containsExactly(tuple("etc", true));
	}

	@Test
	void 여러_Apple_장르가_같은_장르로_묶이면_한_번만_저장된다() {
		// 일렉트로닉(7), 댄스(17) → 둘 다 electronic
		given(appleMusicClient.getTrack(trackId))
			.willReturn(Optional.of(catalogTrack(List.of("일렉트로닉", "댄스", "팝"))));

		TrackResponse response = trackService.getTrack(trackId, null);

		assertThat(response.genres())
			.extracting(GenreResponse::slug, GenreResponse::primary)
			.containsExactly(tuple("electronic", true), tuple("pop", false));
	}

	@Test
	void Apple에도_없는_곡이면_404이고_아무것도_저장하지_않는다() {
		given(appleMusicClient.getTrack(trackId)).willReturn(Optional.empty());

		assertThatThrownBy(() -> trackService.getTrack(trackId, null))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.TRACK_NOT_FOUND);

		assertThat(countByAppleId("tracks", trackId)).isZero();
	}

	@Test
	void 같은_곡을_두_번_upsert하면_행이_늘지_않고_값만_갱신된다() {
		Long firstId = catalogUpsertService.trackUpsert(catalogTrack(List.of("K-Pop")));
		Long secondId = catalogUpsertService.trackUpsert(catalogTrack(List.of("K-Pop"), "바뀐 제목"));

		assertThat(secondId).isEqualTo(firstId);
		assertThat(countByAppleId("tracks", trackId)).isEqualTo(1);
		assertThat(countByAppleId("artists", artistId)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(*) FROM track_artists WHERE track_id = ?", Integer.class, firstId)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject(
			"SELECT title FROM tracks WHERE id = ?", String.class, firstId)).isEqualTo("바뀐 제목");
	}

	@Test
	void 앨범_정보가_없으면_저장하지_않고_전부_롤백된다() {
		CatalogTrack noAlbum = withAlbum(catalogTrack(List.of("K-Pop")), null);

		assertThatThrownBy(() -> catalogUpsertService.trackUpsert(noAlbum))
			.isInstanceOf(BusinessException.class);

		assertThat(countByAppleId("tracks", trackId)).isZero();
		assertThat(countByAppleId("artists", artistId)).isZero();
	}

	@Test
	void 아티스트_이름이_없으면_곡의_아티스트명으로_저장된다() {
		CatalogTrack track = catalogTrack(List.of("K-Pop"));
		CatalogTrack noArtistName = withArtists(track, List.of(new CatalogArtist(artistId, null, null, null)));

		catalogUpsertService.trackUpsert(noArtistName);

		assertThat(jdbcTemplate.queryForObject(
			"SELECT name FROM artists WHERE apple_id = ?", String.class, artistId))
			.isEqualTo(track.artistName());
	}

	/* ========================= 헬퍼 ========================= */

	private int countByAppleId(String table, String appleId) {
		// table은 테스트 코드의 상수만 넘기므로 문자열 결합해도 안전
		return jdbcTemplate.queryForObject(
			"SELECT count(*) FROM " + table + " WHERE apple_id = ?", Integer.class, appleId);
	}

	private CatalogTrack catalogTrack(List<String> genreNames) {
		return catalogTrack(genreNames, "테스트 곡");
	}

	private CatalogTrack catalogTrack(List<String> genreNames, String title) {
		CatalogAlbum album = new CatalogAlbum(
			albumId, "테스트 앨범", "메인 가수", LocalDate.of(2025, 4, 11),
			"테스트 레이블", "℗ 2025", "8800000000000", 10, false,
			genreNames, "https://music.apple.com/kr/album/" + albumId,
			"https://is1-ssl.mzstatic.com/image/thumb/{w}x{h}bb.jpg", "2b2d42");

		List<CatalogArtist> artists = List.of(
			new CatalogArtist(artistId, "메인 가수", null, "https://music.apple.com/kr/artist/" + artistId),
			new CatalogArtist(featArtistId, "피처링 가수", null, null));

		return new CatalogTrack(
			trackId, "KRA000000001", title, "메인 가수 (Feat. 피처링 가수)", "테스트 앨범",
			215_000L, LocalDate.of(2025, 4, 11), "작곡가", null, 1, 3,
			genreNames, "https://music.apple.com/kr/song/" + trackId,
			"https://audio-ssl.itunes.apple.com/preview.m4a", null, null, true,
			album, artists);
	}

	private CatalogTrack withAlbum(CatalogTrack t, CatalogAlbum album) {
		return new CatalogTrack(t.appleId(), t.isrc(), t.title(), t.artistName(), t.albumName(), t.durationMs(),
			t.releaseDate(), t.composer(), t.contentRating(), t.discNumber(), t.trackNumber(), t.genreNames(),
			t.appleMusicUrl(), t.previewUrl(), t.artworkUrl(), t.artworkBgColor(), t.available(), album, t.artists());
	}

	private CatalogTrack withArtists(CatalogTrack t, List<CatalogArtist> artists) {
		return new CatalogTrack(t.appleId(), t.isrc(), t.title(), t.artistName(), t.albumName(), t.durationMs(),
			t.releaseDate(), t.composer(), t.contentRating(), t.discNumber(), t.trackNumber(), t.genreNames(),
			t.appleMusicUrl(), t.previewUrl(), t.artworkUrl(), t.artworkBgColor(), t.available(), t.album(), artists);
	}
}
