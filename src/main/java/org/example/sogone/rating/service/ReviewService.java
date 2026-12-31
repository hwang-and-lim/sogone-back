package org.example.sogone.rating.service;

import java.util.List;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.repository.RatingQueryRepository;
import org.example.sogone.rating.dto.LikeResponse;
import org.example.sogone.rating.dto.RatingResponse;
import org.example.sogone.rating.dto.ReviewItem;
import org.example.sogone.rating.dto.ReviewRequest;
import org.example.sogone.rating.dto.ReviewSort;
import org.example.sogone.rating.repository.RatingRow;
import org.example.sogone.rating.repository.RatingStatsRepository;
import org.example.sogone.rating.repository.RatingTarget;
import org.example.sogone.rating.repository.ReviewRepository;
import org.example.sogone.rating.repository.StatsDelta;
import org.example.sogone.user.service.UserRestrictionGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.notification.service.NotificationService;

import lombok.RequiredArgsConstructor;

/**
 * 리뷰 쓰기·삭제·목록·좋아요 (API 문서 6-3 ~ 6-6). 곡·앨범 공통.
 * 리뷰는 별점(평가)에 붙는 글이라 별점이 먼저 있어야 한다
 */
@Service
@RequiredArgsConstructor
public class ReviewService {
	private static final int MAX_REVIEW_LENGTH = 1000;
	private static final String REVIEW_REMOVED = "REMOVED";

	private final ReviewRepository reviewRepository;
	private final NotificationService notificationService;
	private final RatingStatsRepository ratingStatsRepository;
	private final RatingQueryRepository ratingQueryRepository;
	private final UserRestrictionGuard userRestrictionGuard;

	/** 리뷰 쓰기·고치기 ("로그인·제한 불가") */
	@Transactional
	public RatingResponse writeReview(RatingTarget target, Long userId, String appleId, ReviewRequest request) {
		userRestrictionGuard.assertCanWrite(userId);
		String review = request.review() == null ? "" : request.review().strip();
		if (review.isEmpty() || review.codePointCount(0, review.length()) > MAX_REVIEW_LENGTH) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		boolean isPublic = request.isPublic() == null || request.isPublic();

		Long targetId = reviewRepository.findTargetId(target, appleId)
			.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));
		RatingRow row = reviewRepository.findForUpdate(target, userId, targetId)
			.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));
		if (REVIEW_REMOVED.equals(row.reviewStatus())) {
			throw new BusinessException(ErrorCode.REVIEW_REMOVED);
		}

		reviewRepository.writeReview(target, row.id(), review, isPublic);
		if (!row.hasReview() && !reviewRepository.hasTags(target, userId, targetId)) {   // 태그만 있어도 이미 세어져 있다
			applyReviewCount(target, userId, targetId, +1);
		}
		return new RatingResponse(row.id(), row.score(), review, isPublic, summary(target, targetId), false);
	}

	/** 글만 삭제 (별점·태그는 남김). 태그가 남아 있으면 계속 리뷰로 보인다 */
	@Transactional
	public void deleteReview(RatingTarget target, Long userId, String appleId) {
		Long targetId = reviewRepository.findTargetId(target, appleId)
			.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));
		RatingRow row = reviewRepository.findForUpdate(target, userId, targetId)
			.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));

		if (row.hasReview()) {
			reviewRepository.clearReview(target, row.id());
			if (!reviewRepository.hasTags(target, userId, targetId)) {
				reviewRepository.clearLikes(target, row.id());
				applyReviewCount(target, userId, targetId, -1);
			}
		}
	}

	/** 리뷰 목록 (공개). DB에 없는 곡·앨범이면 빈 목록 */
	@Transactional(readOnly = true)
	public PageResponse<ReviewItem> getReviews(RatingTarget target, String appleId, ReviewSort sort, int page, int size,
		Long viewerId) {
		if (page < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int safeSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);

		return reviewRepository.findTargetId(target, appleId)
			.map(targetId -> PageResponse.of(
				reviewRepository.findReviews(target, targetId, sort, viewerId, safeSize, (long)page * safeSize),
				page, safeSize, reviewRepository.countReviews(target, targetId, viewerId)))
			.orElseGet(() -> PageResponse.of(List.of(), page, safeSize, 0));
	}

	/** 리뷰 좋아요. 이미 눌렀어도 200 ("로그인·제한 불가") */
	@Transactional
	public LikeResponse like(RatingTarget target, Long userId, Long ratingId) {
		userRestrictionGuard.assertCanWrite(userId);
		Long authorId = reviewRepository.lockVisibleReview(target, ratingId)
			.orElseThrow(() -> new BusinessException(ErrorCode.REVIEW_NOT_FOUND));
		if (reviewRepository.like(target, userId, ratingId)) {
			notificationService.notify(authorId, NotificationType.REVIEW_LIKE, userId,
				target == RatingTarget.TRACK ? TargetType.TRACK_REVIEW : TargetType.ALBUM_REVIEW, ratingId,
				"회원님의 리뷰를 좋아해요");
		}
		return new LikeResponse(reviewRepository.likeCount(target, ratingId), true);
	}

	/** 리뷰 좋아요 취소. 누르지 않았어도 200 */
	@Transactional
	public LikeResponse unlike(RatingTarget target, Long userId, Long ratingId) {
		userRestrictionGuard.assertCanWrite(userId);
		reviewRepository.lockVisibleReview(target, ratingId)
			.orElseThrow(() -> new BusinessException(ErrorCode.REVIEW_NOT_FOUND));
		reviewRepository.unlike(target, userId, ratingId);
		return new LikeResponse(reviewRepository.likeCount(target, ratingId), false);
	}

	private void applyReviewCount(RatingTarget target, Long userId, Long targetId, int diff) {
		StatsDelta delta = StatsDelta.review(diff);
		if (target == RatingTarget.TRACK) {
			ratingStatsRepository.applyTrack(targetId, delta);
		} else {
			ratingStatsRepository.applyAlbum(targetId, delta);
		}
		ratingStatsRepository.applyUser(userId, delta, target == RatingTarget.ALBUM);
	}

	private RatingSummary summary(RatingTarget target, Long targetId) {
		if (target == RatingTarget.TRACK) {
			return ratingQueryRepository.findTrackRatingSummaries(List.of(targetId))
				.getOrDefault(targetId, RatingSummary.empty());
		}
		var detail = ratingQueryRepository.findAlbumRating(targetId);
		return new RatingSummary(detail.average(), detail.count());
	}
}
