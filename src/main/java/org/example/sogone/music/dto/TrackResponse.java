package org.example.sogone.music.dto;

import java.time.LocalDate;
import java.util.List;

import org.example.sogone.music.entity.Track;
import org.example.sogone.music.entity.TrackArtist;
import org.example.sogone.music.entity.TrackGenre;

public record TrackResponse(
	Long id,
	String appleId,
	String title,
	String artistDisplayName,
	Integer durationMs,
	Integer discNumber,
	Integer trackNumber,
	LocalDate releaseDate,
	String composer,
	String contentRating,
	String previewUrl,
	String appleMusicUrl,
	AlbumSummary album,
	List<ArtistSummary> artists,
	List<GenreResponse> genres,
	// true: Apple 장애·한도 초과로 DB에 있는 정보만으로 응답함 (일부 정보가 비어 있을 수 있음)
	boolean partial
) {
	public static TrackResponse from(Track track, List<TrackArtist> artists, List<TrackGenre> genres) {
		return new TrackResponse(
			track.getId(),
			track.getAppleId(),
			track.getTitle(),
			track.getArtistDisplayName(),
			track.getDurationMs(),
			track.getDiscNumber(),
			track.getTrackNumber(),
			track.getReleaseDate(),
			track.getComposer(),
			track.getContentRating(),
			track.getPreviewUrl(),
			track.getAppleUrl(),
			AlbumSummary.from(track.getAlbum()),
			artists.stream().map(ArtistSummary::from).toList(),
			genres.stream().map(GenreResponse::from).toList(),
			false
		);
	}

	/** DB 정보만으로 응답할 때 표시 */
	public TrackResponse asPartial() {
		return new TrackResponse(id, appleId, title, artistDisplayName, durationMs, discNumber, trackNumber,
			releaseDate, composer, contentRating, previewUrl, appleMusicUrl, album, artists, genres, true);
	}
}
