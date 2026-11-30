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
public class TrackGenreId implements Serializable {
	@Column(name = "track_id")
	private Long trackId;

	@Column(name = "genre_id")
	private Long genreId;

	public TrackGenreId(Long trackId, Long genreId) {
		this.trackId = trackId;
		this.genreId = genreId;
	}
}
