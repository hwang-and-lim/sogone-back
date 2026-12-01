package org.example.sogone.music.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "album_artists")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class AlbumArtist {
	@EmbeddedId
	private AlbumArtistId id;

	@MapsId("albumId")
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "album_id")
	private Album album;

	@MapsId("artistId")
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "artist_id")
	private Artist artist;

	@Column(name = "position", nullable = false)
	private int position;

	@Builder
	private AlbumArtist(Album album, Artist artist, int position) {
		this.album = album;
		this.artist = artist;
		this.position = position;
	}
}
