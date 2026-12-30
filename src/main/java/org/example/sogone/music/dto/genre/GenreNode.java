package org.example.sogone.music.dto.genre;

import java.util.List;

/**
 * 장르 목록의 한 노드. 하위 장르는 children에 같은 모양으로 들어간다
 *
 * @param artworkUrl 장르 카드에 쓰는 대표 곡의 앨범 표지 ("{w}x{h}" 템플릿). 보여 줄 표지가 없으면 null
 */
public record GenreNode(
	Long id,
	String name,
	String slug,
	String artworkUrl,
	List<GenreNode> children
) {
}
