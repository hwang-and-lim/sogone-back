package org.example.sogone.external.appleMusic;

import static org.assertj.core.api.Assertions.*;
import static org.example.sogone.external.appleMusic.AppleMusicTestFixtures.*;

import org.example.sogone.external.appleMusic.dto.AppleAlbum;
import org.example.sogone.external.appleMusic.dto.AppleSearchResponse;
import org.example.sogone.external.appleMusic.dto.AppleTrack;
import org.example.sogone.external.appleMusic.dto.AppleTrackResponse;
import org.junit.jupiter.api.Test;

/**
 * Apple JSON → DTO 변환 확인.
 * 필드 이름이 하나라도 틀리면 에러 없이 null이 들어오므로, 값이 실제로 채워지는지 본다.
 * JSON에는 DTO에 없는 필드(href, hasLyrics, meta 등)를 일부러 섞어 두었다.
 */
class AppleMusicDtoTest {

	@Test
	void 곡_조회_응답을_읽는다() {
		AppleTrack track = readJson("song.json", AppleTrackResponse.class).first();

		assertThat(track.id()).isEqualTo("1440857799");
		assertThat(track.attributes().name()).isEqualTo("테스트 곡");
		assertThat(track.attributes().isrc()).isEqualTo("KRA382500001");
		assertThat(track.attributes().durationInMillis()).isEqualTo(245000L);
		assertThat(track.attributes().previewUrl()).endsWith("preview.m4a");
		assertThat(track.attributes().artwork().url()).contains("{w}x{h}");
		assertThat(track.attributes().playParams()).isNotNull();
	}

	@Test
	void include로_받은_앨범과_아티스트를_읽는다() {
		AppleTrack.Relationships rel = readJson("song.json", AppleTrackResponse.class).first().relationships();

		AppleAlbum album = rel.albums().first();
		assertThat(album.id()).isEqualTo("1440857781");
		assertThat(album.attributes().upc()).isEqualTo("8800000000001");
		assertThat(album.attributes().isSingle()).isFalse();

		assertThat(rel.artists().data()).hasSize(2);
		assertThat(rel.artists().data().get(0).attributes().name()).isEqualTo("테스트 아티스트");
		assertThat(rel.artists().data().get(1).attributes()).isNull(); // attributes 없이 오는 경우
	}

	@Test
	void 검색_응답의_songs_키를_tracks로_읽는다() {
		AppleSearchResponse response = readJson("search.json", AppleSearchResponse.class);

		assertThat(response.results().tracks().data()).hasSize(2);
		assertThat(response.results().tracks().next()).contains("offset=2");
		assertThat(response.results().albums()).isNull(); // 요청하지 않은 종류는 키가 빠짐
	}

	@Test
	void 빈_데이터면_first는_null이다() {
		assertThat(new AppleTrackResponse(null).first()).isNull();
		assertThat(new AppleSearchResponse(null).tracksOrNull()).isNull();
	}
}
