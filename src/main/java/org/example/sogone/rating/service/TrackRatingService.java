package org.example.sogone.rating.service;

import java.util.List;
import java.util.Optional;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.entity.Track;
import org.example.sogone.music.repository.RatingQueryRepository;
import org.example.sogone.music.repository.TrackRepository;
import org.example.sogone.music.service.CatalogUpsertService;
import org.example.sogone.rating.dto.RatingRequest;
import org.example.sogone.rating.dto.RatingResponse;
import org.example.sogone.rating.repository.RatingRow;
import org.example.sogone.rating.repository.RatingStatsRepository;
import org.example.sogone.rating.repository.StatsDelta;
import org.example.sogone.rating.repository.TrackRatingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/**
 * 곡 별점 남기기·바꾸기·삭제 (API 문서 6-1, 6-2).
 * - 곡이 DB에 없으면 Apple에서 받아 먼저 저장 (트랜잭션 밖)
 * - 평가 저장 + 통계(track/artist/user/weekly) 갱신 + 들어볼래요 표시는 한 트랜잭션
 */
@Service
@RequiredArgsConstructor
public class TrackRatingService {
	private final TrackRepository trackRepository;
	private final TrackRatingRepository trackRatingRepository;
	private final RatingStatsRepository ratingStatsRepository;
	private final RatingQueryRepository ratingQueryRepository;
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;
	private final TransactionTemplate transactionTemplate;

	public RatingResponse rate(Long userId, String appleId, RatingRequest request) {
		Long trackId = findOrSaveTrack(appleId);
		int score = request.score();
		String source = request.source() == null ? null : request.source().name();

		return transactionTemplate.execute(status -> {
			Optional<RatingRow> existing = trackRatingRepository.findForUpdate(userId, trackId);
			boolean created = false;

			if (existing.isEmpty()) {
				Optional<Long> insertedId = trackRatingRepository.insert(userId, trackId, score, source);
				if (insertedId.isPresent()) {
					created = true;
					applyAll(userId, trackId, StatsDelta.created(score));
					ratingStatsRepository.applyWeekly(trackId, 1, score);
					trackRatingRepository.markWishlistRated(userId, trackId);
				} else {
					// 같은 순간 다른 요청이 먼저 만들었다 → 수정으로 처리
					existing = trackRatingRepository.findForUpdate(userId, trackId);
				}
			}

			if (!created) {
				RatingRow row = existing.orElseThrow();
				if (row.score() != score) {
					trackRatingRepository.updateScore(row.id(), score);
					applyAll(userId, trackId, StatsDelta.changed(row.score(), score));
					if (ratingStatsRepository.isThisWeek(row.createdAt())) {
						ratingStatsRepository.applyWeekly(trackId, 0, score - row.score());
					}
				}
			}

			RatingRow saved = trackRatingRepository.findForUpdate(userId, trackId).orElseThrow();
			return new RatingResponse(saved.id(), saved.score(), saved.review(), saved.isPublic(),
				trackRating(trackId), created);
		});
	}

	/** 별점 삭제: 리뷰·리뷰 좋아요·이 곡에 내가 단 태그도 함께. 곡 데이터는 지우지 않는다 */
	public void delete(Long userId, String appleId) {
		Long trackId = trackRepository.findWithAlbumByAppleId(appleId)
			.map(Track::getId)
			.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));

		transactionTemplate.executeWithoutResult(status -> {
			RatingRow row = trackRatingRepository.findForUpdate(userId, trackId)
				.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));

			trackRatingRepository.deleteReviewLikes(row.id());
			trackRatingRepository.deleteMyTags(userId, trackId);
			trackRatingRepository.delete(row.id());

			applyAll(userId, trackId, StatsDelta.deleted(row.score(), row.hasReview()));
			if (ratingStatsRepository.isThisWeek(row.createdAt())) {
				ratingStatsRepository.applyWeekly(trackId, -1, -row.score());
			}
		});
	}

	private void applyAll(Long userId, Long trackId, StatsDelta delta) {
		ratingStatsRepository.applyTrack(trackId, delta);
		ratingStatsRepository.applyArtistsOfTrack(trackId, delta);
		ratingStatsRepository.applyUser(userId, delta, false);
	}

	private RatingSummary trackRating(Long trackId) {
		return ratingQueryRepository.findTrackRatingSummaries(List.of(trackId))
			.getOrDefault(trackId, RatingSummary.empty());
	}

	/** DB 곡 id. 없으면 Apple에서 받아 저장 (Apple에 없으면 404, 장애면 503) */
	private Long findOrSaveTrack(String appleId) {
		return trackRepository.findWithAlbumByAppleId(appleId)
			.map(Track::getId)
			.orElseGet(() -> {
				CatalogTrack catalog = appleMusicClient.getTrack(appleId)
					.orElseThrow(() -> new BusinessException(ErrorCode.TRACK_NOT_FOUND));
				return catalogUpsertService.trackUpsert(catalog);
			});
	}
}
