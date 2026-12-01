package org.example.sogone.music.dto;

import java.util.List;

import org.example.sogone.music.entity.Album;
import org.example.sogone.music.entity.Artist;
import org.example.sogone.music.entity.Genre;
import org.example.sogone.music.entity.TrackArtist;

public record ArtistResponse(
	Long id,
	String appleId,
	String name,
	String artworkUrl,         // 곡 include로만 저장된 아티스트는 null일 수 있음 → 상세 조회 때 채워짐
	String appleMusicUrl,
	PrimaryGenre primaryGenre, // 아티스트 대표 장르 (artists.primary_genre_id)
	List<AlbumSummary> albums,
	List<ArtistTrackItem> tracks
) {
	public static ArtistResponse from(Artist artist, List<Album> albums, List<TrackArtist> tracks) {
		return new ArtistResponse(
			artist.getId(),
			artist.getAppleId(),
			artist.getName(),
			artist.getArtworkUrl(),
			artist.getAppleUrl(),
			PrimaryGenre.from(artist.getGenre()),
			albums.stream().map(AlbumSummary::from).toList(),
			tracks.stream().map(ta -> ArtistTrackItem.from(ta.getTrack())).toList()
		);
	}

	public record PrimaryGenre(Long id, String name, String slug) {
		static PrimaryGenre from(Genre genre) {
			return new PrimaryGenre(genre.getId(), genre.getName(), genre.getSlug());
		}
	}
}
