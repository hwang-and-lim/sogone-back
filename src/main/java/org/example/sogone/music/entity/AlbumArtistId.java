package org.example.sogone.music.entity;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AlbumArtistId implements Serializable {
	@Column(name = "album_id")
	private Long albumId;

	@Column(name = "artist_id")
	private Long artistId;

	public AlbumArtistId(Long albumId, Long artistId) {
		this.albumId = albumId;
		this.artistId = artistId;
	}
}
