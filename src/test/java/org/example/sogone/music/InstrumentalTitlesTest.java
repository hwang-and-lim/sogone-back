package org.example.sogone.music;

import static org.assertj.core.api.Assertions.*;

import org.example.sogone.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 반주 버전 구분. Java 규칙과 DB 컬럼(tracks.instrumental)의 규칙이 같은지도 확인한다 */
class InstrumentalTitlesTest extends IntegrationTestSupport {

	@ParameterizedTest
	@ValueSource(strings = {"불꽃놀이 (Instrumental)", "서랍 (Inst.)", "서로 (Used to be) (inst.)", "좋니 (Melody MR)",
		"이제 나만 믿어요 (MR)", "곡 (MR Ver.)", "Burning Sunset (불꽃놀이) [Melody Karaoke Version]",
		"이 소설 (Instrumental), Pt. 2", "곡 (연주Inst)", "곡 (Off Vocal)"})
	void 괄호_안에_표시가_있으면_반주_버전(String title) {
		assertThat(InstrumentalTitles.isInstrumental(title)).isTrue();
		assertThat(inDatabase(title)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {"불꽃놀이", "Instagram", "Karaoke", "Karaoke (feat. Lizzo)", "Mr. Chu", "Instrumental",
		"노래 (feat. Mr. Kim)", "노래 (feat. MR BIG)", "곡 (Instagram Ver.)", "(They Long To Be) Close To You"})
	void 일반_곡(String title) {
		assertThat(InstrumentalTitles.isInstrumental(title)).isFalse();
		assertThat(inDatabase(title)).isFalse();
	}

	@Test
	void 검색어가_반주를_찾는지() {
		assertThat(InstrumentalTitles.isWantedBy("불꽃놀이 inst")).isTrue();
		assertThat(InstrumentalTitles.isWantedBy("좋니 MR")).isTrue();
		assertThat(InstrumentalTitles.isWantedBy("좋니 노래방")).isTrue();
		assertThat(InstrumentalTitles.isWantedBy("instagram")).isFalse();
		assertThat(InstrumentalTitles.isWantedBy("하현상 불꽃놀이")).isFalse();
	}

	/** 마이그레이션에 적힌 계산식을 그대로 꺼내 제목에 적용한다 */
	private boolean inDatabase(String title) {
		String expression = jdbcTemplate.queryForObject("""
			SELECT generation_expression FROM information_schema.columns
			WHERE table_name = 'tracks' AND column_name = 'instrumental'""", String.class);
		return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
			"SELECT " + expression + " FROM (SELECT CAST(? AS text) AS title) x", Boolean.class, title));
	}
}
