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
@Table(name = "track_genres")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class TrackGenre {
	@EmbeddedId
	private TrackGenreId id;

	@MapsId("trackId")
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "track_id")
	private Track track;

	@MapsId("genreId")
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "genre_id")
	private Genre genre;

	@Column(name = "is_primary", nullable = false)
	private boolean isPrimary;

	@Builder
	private TrackGenre(Track track, Genre genre, boolean isPrimary) {
		this.track = track;
		this.genre = genre;
		this.isPrimary = isPrimary;
	}
}
