package org.example.sogone.rating.service;

import java.util.Optional;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.music.dto.RatingDetail;
import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.entity.Album;
import org.example.sogone.music.repository.AlbumRepository;
import org.example.sogone.music.repository.RatingQueryRepository;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.rating.dto.RatingRequest;
import org.example.sogone.rating.dto.RatingResponse;
import org.example.sogone.rating.repository.AlbumRatingRepository;
import org.example.sogone.rating.repository.RatingRow;
import org.example.sogone.rating.repository.RatingStatsRepository;
import org.example.sogone.rating.repository.StatsDelta;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/**
 * 앨범 별점 남기기·바꾸기·삭제 (곡과 같은 구조, API 문서 6장).
 * 통계는 album_stats와 user_stats.album_rating_count (아티스트·주간 통계는 곡 평가만 센다)
 */
@Service
@RequiredArgsConstructor
public class AlbumRatingService {
	private final AlbumRepository albumRepository;
	private final AlbumRatingRepository albumRatingRepository;
	private final RatingStatsRepository ratingStatsRepository;
	private final RatingQueryRepository ratingQueryRepository;
	private final TransactionTemplate transactionTemplate;
	private final CatalogEnsureService catalogEnsureService;

	public RatingResponse rate(Long userId, String appleId, RatingRequest request) {
		Long albumId = catalogEnsureService.ensureAlbum(appleId);
		int score = request.score();

		return transactionTemplate.execute(status -> {
			Optional<RatingRow> existing = albumRatingRepository.findForUpdate(userId, albumId);
			boolean created = false;

			if (existing.isEmpty()) {
				if (albumRatingRepository.insert(userId, albumId, score).isPresent()) {
					created = true;
					apply(userId, albumId, StatsDelta.created(score));
				} else {
					existing = albumRatingRepository.findForUpdate(userId, albumId);   // 동시에 먼저 만들어짐
				}
			}
			if (!created) {
				RatingRow row = existing.orElseThrow();
				if (row.score() != score) {
					albumRatingRepository.updateScore(row.id(), score);
					apply(userId, albumId, StatsDelta.changed(row.score(), score));
				}
			}

			RatingRow saved = albumRatingRepository.findForUpdate(userId, albumId).orElseThrow();
			RatingDetail detail = ratingQueryRepository.findAlbumRating(albumId);
			return new RatingResponse(saved.id(), saved.score(), saved.review(), saved.isPublic(),
				new RatingSummary(detail.average(), detail.count()), created);
		});
	}

	/** 별점 삭제 (리뷰·리뷰 좋아요 함께). 앨범 데이터는 지우지 않는다 */
	public void delete(Long userId, String appleId) {
		Long albumId = albumRepository.findByAppleId(appleId)
			.map(Album::getId)
			.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));

		transactionTemplate.executeWithoutResult(status -> {
			RatingRow row = albumRatingRepository.findForUpdate(userId, albumId)
				.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));
			albumRatingRepository.deleteWithLikes(row.id());
			apply(userId, albumId, StatsDelta.deleted(row.score(), row.hasReview()));
		});
	}

	private void apply(Long userId, Long albumId, StatsDelta delta) {
		ratingStatsRepository.applyAlbum(albumId, delta);
		ratingStatsRepository.applyUser(userId, delta, true);
	}

}
