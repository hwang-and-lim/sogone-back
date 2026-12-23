package org.example.sogone.music.dto;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.springframework.web.util.UriUtils;

/**
 * 스트리밍 앱 바로가기 링크 4개 (곡·앨범 상세 공용). 화면 버튼 순서(유튜브 뮤직·멜론·애플 뮤직·스포티파이) 그대로 둔다.
 * - 애플 뮤직: Apple이 준 곡·앨범 URL 그대로
 * - 나머지: "제목 + 아티스트명" 검색 링크 (각 서비스의 ID를 모르므로 검색 결과로 연결)
 */
public record StreamingLinks(
	String youtubeMusic,
	String melon,
	String appleMusic,
	String spotify
) {
	public static StreamingLinks of(String title, String artistName, String appleMusicUrl) {
		String query = (title + " " + (artistName == null ? "" : artistName)).strip();
		String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);   // 쿼리 문자열용 (공백 → +)

		return new StreamingLinks(
			"https://music.youtube.com/search?q=" + encodedQuery,
			"https://www.melon.com/search/total/index.htm?q=" + encodedQuery,
			appleMusicUrl,
			// 스포티파이는 검색어가 경로에 들어가므로 경로용 인코딩 (공백 → %20)
			"https://open.spotify.com/search/" + UriUtils.encodePathSegment(query, StandardCharsets.UTF_8)
		);
	}
}
