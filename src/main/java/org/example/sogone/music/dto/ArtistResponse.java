package org.example.sogone.music.dto;

import java.util.List;

/**
 * 아티스트 상세 응답: GET /api/artists/{appleId}
 * - 아티스트 정보·통계·팔로우 여부: DB
 * - 인기곡·앨범·비슷한 아티스트: Apple 뷰(12시간 캐시) + DB 별점. Apple 장애 시 DB에 있는 것만 (partial)
 */
public record ArtistResponse(
	Long id,
	String appleId,
	String name,
	String artworkUrl,
	String appleMusicUrl,
	List<GenreSummary> genres,           // 대표 장르 (artists.primary_genre_id)
	ArtistStats stats,                   // 팔로워 수, 곡 평가 합계 (artist_stats)
	boolean isFollowing,                 // 내가 팔로우 중인지 (비로그인이면 false)
	List<TrackCard> topTracks,           // 인기곡 (별점·내 별점 포함)
	List<ArtistAlbumItem> albums,        // 정규 앨범 첫 페이지
	String albumsNextCursor,             // 디스코그래피 더보기 cursor. 마지막이면 null
	List<ArtistCard> similarArtists,
	// true: Apple 장애·한도 초과로 DB에 있는 정보만으로 응답함
	boolean partial
) {
	public ArtistResponse asPartial() {
		return new ArtistResponse(id, appleId, name, artworkUrl, appleMusicUrl, genres, stats, isFollowing,
			topTracks, albums, albumsNextCursor, similarArtists, true);
	}
}
