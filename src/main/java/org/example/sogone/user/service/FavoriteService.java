package org.example.sogone.user.service;

import java.util.List;
import java.util.Map;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.music.dto.GenreSummary;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.user.dto.FavoriteTrackItem;
import org.example.sogone.user.repository.FavoriteRepository;
import org.example.sogone.user.repository.UserRelationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/** 인생곡·즐겨찾는 장르 (API 문서 4-2, 8-2, 8-3) */
@Service
@RequiredArgsConstructor
public class FavoriteService {
	private static final int MAX_FAVORITE_TRACKS = 10;
	private static final String SOURCE_PROFILE = "PROFILE";

	private final FavoriteRepository favoriteRepository;
	private final UserRelationRepository userRelationRepository;
	private final CatalogEnsureService catalogEnsureService;
	private final TransactionTemplate transactionTemplate;

	/** 남의 인생곡 (공개). 탈퇴했거나 나를 차단한 사용자는 404 */
	@Transactional(readOnly = true)
	public List<FavoriteTrackItem> getFavoriteTracks(Long userId, Long viewerId) {
		if (!userRelationRepository.isActiveUser(userId) || userRelationRepository.isBlocking(userId, viewerId)) {
			throw new BusinessException(ErrorCode.USER_NOT_FOUND);
		}
		return favoriteRepository.findFavoriteTracks(userId);
	}

	/**
	 * 인생곡 편집: 0~10곡, 보낸 순서가 position. 새로 들어온 곡은 source = PROFILE, 원래 있던 곡은 source 유지.
	 * DB에 없는 곡은 Apple에서 받아 먼저 저장한다 (트랜잭션 밖)
	 */
	public List<FavoriteTrackItem> replaceFavoriteTracks(Long userId, List<String> appleIds) {
		List<String> distinct = appleIds.stream().distinct().toList();
		if (distinct.size() > MAX_FAVORITE_TRACKS) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		List<Long> trackIds = distinct.stream().map(catalogEnsureService::ensureTrack).toList();

		transactionTemplate.executeWithoutResult(status -> {
			Map<Long, String> existing = favoriteRepository.findFavoriteSources(userId);
			List<String> sources = trackIds.stream().map(id -> existing.getOrDefault(id, SOURCE_PROFILE)).toList();
			favoriteRepository.replaceFavoriteTracks(userId, trackIds, sources);
		});
		return favoriteRepository.findFavoriteTracks(userId);
	}

	@Transactional(readOnly = true)
	public List<GenreSummary> getFavoriteGenres(Long userId) {
		return favoriteRepository.findFavoriteGenres(userId);
	}

	/** 즐겨찾는 장르 편집: 1개 이상, 보낸 순서가 sort_order. 없는·비활성 장르가 있으면 400 */
	@Transactional
	public List<GenreSummary> replaceFavoriteGenres(Long userId, List<Long> genreIds) {
		List<Long> distinct = genreIds == null ? List.of() : genreIds.stream().distinct().toList();
		if (distinct.isEmpty() || favoriteRepository.countActiveGenres(distinct) != distinct.size()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		favoriteRepository.replaceFavoriteGenres(userId, distinct);
		return favoriteRepository.findFavoriteGenres(userId);
	}
}
