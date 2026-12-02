package org.example.sogone.music.dto;

import java.time.LocalDate;
import java.util.List;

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
	// true: Apple 장애·한도 초과로 DB에 있는 정보만으로 응답함 (일부 정보가 비어 있을 수 있음)
	boolean partial
) {
	public static AlbumResponse from(Album album, List<AlbumArtist> artists, List<Track> tracks) {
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
			tracks.stream().map(AlbumTrackItem::from).toList(),
			false
		);
	}

	/** DB 정보만으로 응답할 때 표시 */
	public AlbumResponse asPartial() {
		return new AlbumResponse(id, appleId, title, artistDisplayName, releaseDate, recordLabel, copyright,
			trackCount, single, artworkUrl, artworkBgColor, appleMusicUrl, artists, tracks, true);
	}
}
