package org.example.sogone.rating.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.rating.dto.UserRatingSort;
import org.example.sogone.rating.dto.UserRatingsPage;
import org.example.sogone.rating.repository.RatingTarget;
import org.example.sogone.rating.repository.UserRatingQueryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** 사용자 평가 목록 (내 평가·남의 평가 공통) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserRatingService {
	private final UserRatingQueryRepository userRatingQueryRepository;

	/**
	 * @param ownerId  목록 주인
	 * @param viewerId 보는 사람 (likedByMe 계산, 비로그인이면 null)
	 */
	public UserRatingsPage getRatings(RatingTarget target, Long ownerId, Long viewerId, Integer score,
		UserRatingSort sort, int page, int size) {
		return getRatings(target, ownerId, viewerId, score, sort, page, size, false);
	}

	/** @param reviewOnly true면 보는 사람에게 리뷰 글이 보이는 평가만 (남의 목록의 "리뷰만" 필터) */
	public UserRatingsPage getRatings(RatingTarget target, Long ownerId, Long viewerId, Integer score,
		UserRatingSort sort, int page, int size, boolean reviewOnly) {
		if (page < 0 || (score != null && (score < 1 || score > 10))) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int safeSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
		boolean owner = ownerId.equals(viewerId);

		var content = userRatingQueryRepository.findRatings(target, ownerId, viewerId, owner, score, reviewOnly, sort, safeSize,
			(long)page * safeSize);
		long total = userRatingQueryRepository.count(target, ownerId, score, owner, reviewOnly);
		PageResponse<?> paging = PageResponse.of(content, page, safeSize, total);

		return new UserRatingsPage(content, page, safeSize, total, paging.hasNext(),
			userRatingQueryRepository.scoreCounts(target, ownerId));
	}
}
