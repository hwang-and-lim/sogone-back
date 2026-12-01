package org.example.sogone.music.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "genre_apple_map")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class GenreAppleMap {
	@Id
	private String appleGenreId;

	@Column(name = "apple_genre_name", nullable = false)
	private String appleGenreName;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "genre_id", nullable = false)
	private Genre genre;

	@Builder
	private GenreAppleMap(String appleGenreId, String appleGenreName, Genre genre) {
		this.appleGenreId = appleGenreId;
		this.appleGenreName = appleGenreName;
		this.genre = genre;
	}
}
