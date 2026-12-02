package org.example.sogone.music.dto.genre;

import java.util.List;

/** 장르 목록의 한 노드. 하위 장르는 children에 같은 모양으로 들어간다 */
public record GenreNode(
	Long id,
	String name,
	String slug,
	List<GenreNode> children
) {
}
