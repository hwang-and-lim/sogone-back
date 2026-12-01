package org.example.sogone.external.appleMusic;

import java.util.List;

/**
 * 아티스트 상세 조회 결과.
 *
 * @param artist     아티스트 기본 정보 (이미지·URL 포함)
 * @param genreNames 아티스트 장르 이름 (attributes.genreNames). 아티스트 대표 장르를 정하는 데 사용
 * @param albums     아티스트 앨범 목록 (relationships.albums, 한 페이지분)
 */
public record CatalogArtistDetail(
	CatalogArtist artist,
	List<String> genreNames,
	List<CatalogAlbum> albums
) {
}
