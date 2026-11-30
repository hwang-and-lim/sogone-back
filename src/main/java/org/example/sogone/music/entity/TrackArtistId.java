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
public class TrackArtistId implements Serializable {
	@Column(name = "track_id")
	private Long trackId;

	@Column(name = "artist_id")
	private Long artistId;

	public TrackArtistId(Long trackId, Long artistId) {
		this.trackId = trackId;
		this.artistId = artistId;
	}
}
