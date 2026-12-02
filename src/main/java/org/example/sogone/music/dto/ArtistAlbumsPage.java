package org.example.sogone.music.dto;

import java.util.List;

/**
 * 디스코그래피 더보기 응답: GET /api/artists/{appleId}/albums?cursor=
 *
 * @param nextCursor 다음 페이지 cursor. 마지막이면 null
 */
public record ArtistAlbumsPage(
	List<ArtistAlbumItem> albums,
	String nextCursor
) {
}
