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
@Table(name = "track_artists")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class TrackArtist {
	public static final String ROLE_MAIN = "MAIN";

	@EmbeddedId
	private TrackArtistId id;

	@MapsId("trackId")
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "track_id")
	private Track track;

	@MapsId("artistId")
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "artist_id")
	private Artist artist;

	@Column(name = "role")
	private String role;

	@Column(name = "position", nullable = false)
	private int position;

	@Builder
	private TrackArtist(Track track, Artist artist, String role, int position) {
		this.track = track;
		this.artist = artist;
		this.role = (role == null) ? ROLE_MAIN : role;
		this.position = position;
	}
}
