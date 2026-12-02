package org.example.sogone.search.dto;

import java.util.List;

import org.example.sogone.search.dto.SearchItems.AlbumItem;
import org.example.sogone.search.dto.SearchItems.ArtistItem;
import org.example.sogone.search.dto.SearchItems.TrackItem;
import org.example.sogone.search.dto.SearchItems.UserItem;

/**
 * 통합 검색 (type=ALL): 종류별 최대 5개.
 *
 * @param partial Apple 검색을 못 해서 DB 결과만 담았으면 true
 */
public record SearchAllResponse(
	List<TrackItem> tracks,
	List<AlbumItem> albums,
	List<ArtistItem> artists,
	List<UserItem> users,
	boolean partial
) {
}
