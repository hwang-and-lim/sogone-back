package org.example.sogone.external.appleMusic;

import java.util.List;

/**
 * 앨범 목록 한 페이지 (디스코그래피 더보기).
 *
 * @param nextOffset 다음 페이지 offset. 마지막 페이지면 null
 */
public record CatalogAlbumPage(
	List<CatalogAlbum> albums,
	Integer nextOffset
) {
	public static CatalogAlbumPage empty() {
		return new CatalogAlbumPage(List.of(), null);
	}
}
