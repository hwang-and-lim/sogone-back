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
@Table(name = "albums")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class Album extends BaseCreatedTimeEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "primary_genre_id", nullable = false)
	private Genre genre;

	@Column(name = "apple_id", nullable = false, unique = true)
	private String appleId;

	@Column(name = "upc")
	private String upc;

	@Column(name = "title", nullable = false)
	private String title;

	@Column(name = "artist_display_name", nullable = false)
	private String artistDisplayName;

	@Column(name = "release_date")
	private LocalDate releaseDate;

	@Column(name = "record_label")
	private String recordLabel;

	@Column(name = "copyright")
	private String copyright;

	@Column(name = "track_count")
	private Integer trackCount;

	@Column(name = "is_single", nullable = false)
	private boolean isSingle;

	@Column(name = "artwork_url")
	private String artworkUrl;

	@Column(name = "artwork_bg_color")
	private String artworkBgColor;

	@Column(name = "apple_url")
	private String appleUrl;

	@Column(name = "synced_at", nullable = false)
	private Instant syncedAt;

	@Column(name = "available", nullable = false)
	private boolean available;

	// 앨범 상세(수록곡·앨범 아티스트 포함)로 저장한 시각. null이면 곡 저장으로만 생긴 불완전한 앨범
	@Column(name = "detail_synced_at")
	private Instant detailSyncedAt;

	@Builder
	private Album(
		Genre genre,
		String appleId,
		String upc,
		String title,
		String artistDisplayName,
		LocalDate releaseDate,
		String recordLabel,
		String copyright,
		Integer trackCount,
		String artworkUrl,
		String artworkBgColor,
		String appleUrl,
		Instant syncedAt,
		boolean isSingle
	) {
		this.genre = genre;
		this.appleId = appleId;
		this.upc = upc;
		this.title = title;
		this.artistDisplayName = artistDisplayName;
		this.releaseDate = releaseDate;
		this.recordLabel = recordLabel;
		this.copyright = copyright;
		this.trackCount = trackCount;
		this.artworkUrl = artworkUrl;
		this.artworkBgColor = artworkBgColor;
		this.appleUrl = appleUrl;
		this.syncedAt = syncedAt;
		this.isSingle = isSingle;
		this.available = true;
	}
}
