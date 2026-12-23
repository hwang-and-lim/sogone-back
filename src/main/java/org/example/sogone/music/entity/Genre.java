package org.example.sogone.music.entity;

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
@Table(name = "genres")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class Genre {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "parent_id")
	private Genre parentGenre;

	@Column(name = "name", nullable = false)
	private String name;

	@Column(name = "slug", nullable = false, unique = true)
	private String slug;

	@Column(name = "sort_order", nullable = false)
	private int sortOrder;

	@Column(name = "is_active", nullable = false)
	private boolean isActive;

	@Builder
	private Genre(
		Genre parentGenre,
		String name,
		String slug,
		int sortOrder
	) {
		this.parentGenre = parentGenre;
		this.name = name;
		this.slug = slug;
		this.sortOrder = sortOrder;
		this.isActive = true;
	}
}
