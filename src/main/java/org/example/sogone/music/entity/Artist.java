package org.example.sogone.music.entity;

import java.time.Instant;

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
@Table(name = "artists")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class Artist extends BaseCreatedTimeEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "primary_genre_id", nullable = false)
	private Genre genre;

	@Column(name = "apple_id", nullable = false, unique = true)
	private String appleId;

	@Column(name = "name", nullable = false)
	private String name;

	@Column(name = "artwork_url")
	private String artworkUrl;

	@Column(name = "apple_url")
	private String appleUrl;

	@Column(name = "synced_at", nullable = false)
	private Instant syncedAt;

	@Column(name = "available", nullable = false)
	private boolean available;

	// 아티스트 상세(이미지·장르·앨범 목록)로 저장한 시각. null이면 곡·앨범 저장으로만 생긴 불완전한 아티스트
	@Column(name = "detail_synced_at")
	private Instant detailSyncedAt;

	@Builder
	private Artist(
		Genre genre,
		String appleId,
		String name,
		String artworkUrl,
		String appleUrl,
		Instant syncedAt
	) {
		this.genre = genre;
		this.appleId = appleId;
		this.name = name;
		this.artworkUrl = artworkUrl;
		this.appleUrl = appleUrl;
		this.syncedAt = syncedAt;
		this.available = true;
	}
}
