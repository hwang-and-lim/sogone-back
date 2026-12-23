package org.example.sogone.external.appleMusic;

import java.util.List;

/**
 * 아티스트 상세 조회 결과 (Apple views=top-songs,full-albums,similar-artists).
 *
 * @param artist           아티스트 기본 정보 (이미지·URL 포함)
 * @param genreNames       아티스트 장르 이름 (attributes.genreNames). 아티스트 대표 장르를 정하는 데 사용
 * @param albums           정규 앨범 첫 페이지 (full-albums)
 * @param topTracks        인기곡 (top-songs). 앨범 id가 없어 DB에 저장하지 않고 응답에만 쓴다
 * @param similarArtists   비슷한 아티스트 (similar-artists)
 * @param albumsNextOffset 정규 앨범 다음 페이지 offset. 마지막 페이지면 null
 */
public record CatalogArtistDetail(
	CatalogArtist artist,
	List<String> genreNames,
	List<CatalogAlbum> albums,
	List<CatalogTrack> topTracks,
	List<CatalogArtist> similarArtists,
	Integer albumsNextOffset
) {
}
