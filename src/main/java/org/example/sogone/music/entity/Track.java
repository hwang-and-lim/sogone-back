package org.example.sogone.music.entity;

import java.time.Instant;
import java.time.LocalDate;

import org.example.sogone.global.common.BaseCreatedTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "tracks")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class Track extends BaseCreatedTimeEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "album_id", nullable = false)
	private Album album;

	@Column(name = "apple_id", unique = true, nullable = false)
	private String appleId;

	@Column(name = "isrc")
	private String isrc;

	@Column(name = "title", nullable = false)
	private String title;

	@Column(name = "artist_display_name", nullable = false)
	private String artistDisplayName;

	@Column(name = "duration_ms")
	private Integer durationMs;

	@Column(name = "disc_number")
	private Integer discNumber;

	@Column(name = "track_number")
	private Integer trackNumber;

	@Column(name = "composer")
	private String composer;

	@Column(name = "content_rating")
	private String contentRating;

	@Column(name = "release_date")
	private LocalDate releaseDate;

	@Column(name = "preview_url")
	private String previewUrl;

	@Column(name = "apple_url")
	private String appleUrl;

	@Column(name = "synced_at", nullable = false)
	private Instant syncedAt;

	@Column(name = "available", nullable = false)
	private boolean available;

	@Builder
	private Track(
		Album album,
		String appleId,
		String isrc,
		String title,
		String artistDisplayName,
		Integer durationMs,
		Integer discNumber,
		Integer trackNumber,
		String composer,
		String contentRating,
		LocalDate releaseDate,
		String previewUrl,
		String appleUrl,
		Instant syncedAt
	) {
		this.album = album;
		this.appleId = appleId;
		this.isrc = isrc;
		this.title = title;
		this.artistDisplayName = artistDisplayName;
		this.durationMs = durationMs;
		this.discNumber = discNumber;
		this.trackNumber = trackNumber;
		this.composer = composer;
		this.contentRating = contentRating;
		this.releaseDate = releaseDate;
		this.previewUrl = previewUrl;
		this.appleUrl = appleUrl;
		this.syncedAt = syncedAt;
		this.available = true;
	}
}
