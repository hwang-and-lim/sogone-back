package org.example.sogone.music.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.dto.GenreSummary;
import org.example.sogone.music.dto.genre.GenreDetailResponse;
import org.example.sogone.music.dto.genre.GenreNode;
import org.example.sogone.music.dto.genre.GenreTrackItem;
import org.example.sogone.music.dto.genre.GenreTrackSort;
import org.example.sogone.music.entity.Genre;
import org.example.sogone.music.repository.GenreQueryRepository;
import org.example.sogone.music.repository.GenreRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** 장르 목록·상세·장르의 곡 (모두 DB만, 읽기 전용) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GenreService {
	private final GenreRepository genreRepository;
	private final GenreQueryRepository genreQueryRepository;

	/** 활성 장르를 트리로: 최상위 장르 목록, 하위 장르는 children (sort_order 순) */
	public List<GenreNode> getGenres() {
		List<Genre> genres = genreRepository.findAllActive();   // 이미 sort_order 순

		// 부모 id → 자식 목록 (정렬 순서 유지)
		Map<Long, List<Genre>> childrenByParent = new LinkedHashMap<>();
		List<Genre> roots = new ArrayList<>();
		for (Genre genre : genres) {
			if (genre.getParentGenre() == null) {
				roots.add(genre);
			} else {
				childrenByParent.computeIfAbsent(genre.getParentGenre().getId(), id -> new ArrayList<>()).add(genre);
			}
		}
		// 부모가 비활성이면 그 자식들은 트리에 붙을 곳이 없어 나오지 않는다
		Map<Long, String> artworks = genreQueryRepository.findArtworkUrls();
		return roots.stream().map(root -> toNode(root, childrenByParent, artworks)).toList();
	}

	public GenreDetailResponse getGenre(String slug, Long userId) {
		Genre genre = findGenre(slug);
		Genre parent = genre.getParentGenre();

		return new GenreDetailResponse(
			genre.getId(),
			genre.getName(),
			genre.getSlug(),
			parent == null ? null : GenreSummary.from(parent),
			genreRepository.findActiveChildren(genre.getId()).stream().map(GenreSummary::from).toList(),
			genreQueryRepository.findTopTags(genre.getId()),
			genreQueryRepository.isFavoriteGenre(userId, genre.getId())
		);
	}

	/** 장르의 곡 (하위 장르의 곡 포함). size는 1~50으로 맞춘다 */
	public PageResponse<GenreTrackItem> getGenreTracks(String slug, GenreTrackSort sort, int page, int size) {
		if (page < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int safeSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
		Genre genre = findGenre(slug);

		List<Long> genreIds = new ArrayList<>();
		genreIds.add(genre.getId());
		genreRepository.findActiveChildren(genre.getId()).forEach(child -> genreIds.add(child.getId()));

		List<GenreTrackItem> content = genreQueryRepository.findTracks(genreIds, sort, page, safeSize);
		long total = genreQueryRepository.countTracks(genreIds, sort);
		return PageResponse.of(content, page, safeSize, total);
	}

	private Genre findGenre(String slug) {
		return genreRepository.findActiveBySlug(slug)
			.orElseThrow(() -> new BusinessException(ErrorCode.GENRE_NOT_FOUND));
	}

	private GenreNode toNode(Genre genre, Map<Long, List<Genre>> childrenByParent, Map<Long, String> artworks) {
		List<GenreNode> children = childrenByParent.getOrDefault(genre.getId(), List.of()).stream()
			.map(child -> toNode(child, childrenByParent, artworks))
			.toList();
		return new GenreNode(genre.getId(), genre.getName(), genre.getSlug(), artworks.get(genre.getId()), children);
	}
}
