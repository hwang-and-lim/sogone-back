package org.example.sogone.music.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.example.sogone.music.entity.Album;
import org.example.sogone.music.entity.AlbumArtist;
import org.example.sogone.music.entity.Track;

public record AlbumResponse(
	Long id,
	String appleId,
	String title,
	String artistDisplayName,
	LocalDate releaseDate,
	String recordLabel,
	String copyright,
	Integer trackCount,          // Apple 기준 전체 곡 수 (아래 tracks 개수와 다를 수 있음: 지역 제한 등)
	boolean single,              // JSON 키를 "single"로 두려고 isSingle 대신 single
	String artworkUrl,           // "{w}x{h}" 템플릿. 클라이언트가 크기를 넣어 사용
	String artworkBgColor,
	String appleMusicUrl,
	List<ArtistSummary> artists,
	List<AlbumTrackItem> tracks,
	// 스트리밍 앱 바로가기 (애플은 앨범 URL, 나머지는 "앨범 제목 + 아티스트명" 검색)
	StreamingLinks links,
	// 앨범 별점 통계 (album_stats)
	RatingDetail rating,
	// 내 앨범 평가 (평가하지 않았거나 비로그인이면 null)
	MyRating myRating,
	// true: Apple 장애·한도 초과로 DB에 있는 정보만으로 응답함 (일부 정보가 비어 있을 수 있음)
	boolean partial
) {
	/**
	 * @param tracks       수록곡 (디스크·트랙 번호 순)
	 * @param trackRatings 수록곡 id → 별점 (한 번에 조회한 결과. 없는 곡은 빈 별점)
	 * @param myScores     수록곡 id → 내 별점 (비로그인이면 빈 Map)
	 * @param rating       앨범 별점 통계 (album_stats)
	 * @param myRating     내 앨범 평가 (없으면 null)
	 */
	public static AlbumResponse from(Album album, List<AlbumArtist> artists, List<Track> tracks,
		Map<Long, RatingSummary> trackRatings, Map<Long, Integer> myScores,
		RatingDetail rating, MyRating myRating) {
		return new AlbumResponse(
			album.getId(),
			album.getAppleId(),
			album.getTitle(),
			album.getArtistDisplayName(),
			album.getReleaseDate(),
			album.getRecordLabel(),
			album.getCopyright(),
			album.getTrackCount(),
			album.isSingle(),
			album.getArtworkUrl(),
			album.getArtworkBgColor(),
			album.getAppleUrl(),
			artists.stream().map(aa -> ArtistSummary.from(aa.getArtist())).toList(),
			tracks.stream()
				.map(track -> AlbumTrackItem.from(
					track,
					trackRatings.getOrDefault(track.getId(), RatingSummary.empty()),
					myScores.get(track.getId())))
				.toList(),
			StreamingLinks.of(album.getTitle(), album.getArtistDisplayName(), album.getAppleUrl()),
			rating,
			myRating,
			false
		);
	}

	/** DB 정보만으로 응답할 때 표시 */
	public AlbumResponse asPartial() {
		return new AlbumResponse(id, appleId, title, artistDisplayName, releaseDate, recordLabel, copyright,
			trackCount, single, artworkUrl, artworkBgColor, appleMusicUrl, artists, tracks, links, rating, myRating, true);
	}
}
