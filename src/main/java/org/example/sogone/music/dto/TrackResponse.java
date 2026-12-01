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
	List<GenreResponse> genres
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
			genres.stream().map(GenreResponse::from).toList()
		);
	}
}
