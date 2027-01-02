package org.example.sogone.music;

import java.util.regex.Pattern;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 제목으로 반주 버전(가수의 목소리가 없는 버전)을 구분한다.
 * 저장된 곡은 DB의 tracks.instrumental을 쓰고, 이 클래스는 아직 저장하지 않은 Apple 곡에 쓴다. 두 규칙은 같아야 한다
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class InstrumentalTitles {
	/** 괄호 안의 단어만 본다: "서랍 (Inst.)"은 반주, "Instagram"·"Karaoke"·"(feat. Mr. Kim)"은 일반 곡 */
	private static final Pattern TITLE = Pattern.compile(
		"[(\\[][^)\\]]*(?<![a-z])(inst|instrumental|karaoke|off[ -]?vocal|mr(?=\\s*([)\\]]|ver)))(?![a-z])",
		Pattern.CASE_INSENSITIVE);
	private static final Pattern QUERY = Pattern.compile(
		"(?<![a-z])(inst|instrumental|karaoke|off[ -]?vocal|mr)(?![a-z])|반주|노래방", Pattern.CASE_INSENSITIVE);

	public static boolean isInstrumental(String title) {
		return title != null && TITLE.matcher(title).find();
	}

	/** 검색어가 반주 버전을 찾는 것인지 */
	public static boolean isWantedBy(String query) {
		return QUERY.matcher(query).find();
	}
}
