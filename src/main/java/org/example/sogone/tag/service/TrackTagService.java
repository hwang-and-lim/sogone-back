package org.example.sogone.tag.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.rating.repository.RatingRow;
import org.example.sogone.rating.repository.RatingStatsRepository;
import org.example.sogone.rating.repository.RatingTarget;
import org.example.sogone.rating.repository.ReviewRepository;
import org.example.sogone.rating.repository.StatsDelta;
import org.example.sogone.tag.dto.TagSummary;
import org.example.sogone.tag.repository.TagRepository;
import org.example.sogone.user.service.UserRestrictionGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * 곡에 태그 달기 (API 문서 7-2) + 태그 통계(tag_stats) 갱신.
 * 통계는 전체 장르 행(genre_id NULL)과 곡의 대표 장르 행 두 곳에 센다
 */
@Service
@RequiredArgsConstructor
public class TrackTagService {
	public static final int MAX_TAGS = 5;

	private final TagRepository tagRepository;
	private final ReviewRepository reviewRepository;
	private final RatingStatsRepository ratingStatsRepository;
	private final UserRestrictionGuard userRestrictionGuard;

	/**
	 * 이 곡에 내가 단 태그를 보낸 목록으로 통째로 바꾼다. 별점이 없으면 404 RATING_NOT_FOUND.
	 * 글 없이 태그만 있어도 리뷰로 보이므로 리뷰 수도 함께 맞춘다
	 * @param isPublic 리뷰 공개 여부 (null이면 그대로)
	 */
	@Transactional
	public List<TagSummary> replaceMyTags(Long userId, String appleId, List<String> rawNames, Boolean isPublic) {
		userRestrictionGuard.assertCanWrite(userId);
		Set<String> names = new LinkedHashSet<>();
		rawNames.forEach(raw -> names.add(TagNameNormalizer.normalize(raw)));
		if (names.size() > MAX_TAGS) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}

		Long trackId = reviewRepository.findTargetId(RatingTarget.TRACK, appleId)
			.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));
		RatingRow rating = reviewRepository.findForUpdate(RatingTarget.TRACK, userId, trackId)
			.orElseThrow(() -> new BusinessException(ErrorCode.RATING_NOT_FOUND));

		List<Long> wanted = new ArrayList<>();
		for (String name : names) {
			Long tagId = tagRepository.findOrCreate(name, userId);
			if (!tagRepository.isActive(tagId)) {
				throw new BusinessException(ErrorCode.INVALID_TAG);   // 운영자가 숨긴 태그
			}
			wanted.add(tagId);
		}

		List<Long> current = tagRepository.findMyTagIds(userId, trackId);
		Long genreId = tagRepository.findPrimaryGenreId(trackId).orElse(null);
		for (Long tagId : current) {
			if (!wanted.contains(tagId)) {
				removeWithStats(userId, trackId, tagId, genreId);
			}
		}
		for (Long tagId : wanted) {
			if (!current.contains(tagId)) {
				addWithStats(userId, trackId, tagId, genreId);
			}
		}
		if (!Set.copyOf(current).equals(Set.copyOf(wanted)) || (isPublic != null && isPublic != rating.isPublic())) {
			reviewRepository.touch(RatingTarget.TRACK, rating.id(), isPublic);
		}
		if (!rating.hasReview() && current.isEmpty() != wanted.isEmpty()) {
			if (wanted.isEmpty()) {
				reviewRepository.clearLikes(RatingTarget.TRACK, rating.id());
			}
			StatsDelta delta = StatsDelta.review(wanted.isEmpty() ? -1 : 1);
			ratingStatsRepository.applyTrack(trackId, delta);
			ratingStatsRepository.applyUser(userId, delta, false);
		}
		return tagRepository.findTags(wanted);
	}

	/** 별점을 지울 때 이 곡에 내가 단 태그를 모두 지우고 통계도 되돌린다 (평가 삭제와 같은 트랜잭션) */
	@Transactional(propagation = Propagation.MANDATORY)
	public void clearMyTags(Long userId, Long trackId) {
		Long genreId = tagRepository.findPrimaryGenreId(trackId).orElse(null);
		for (Long tagId : tagRepository.findMyTagIds(userId, trackId)) {
			removeWithStats(userId, trackId, tagId, genreId);
		}
	}

	private void addWithStats(Long userId, Long trackId, Long tagId, Long genreId) {
		boolean firstUseAll = tagRepository.countUserUses(userId, tagId, null) == 0;
		boolean firstUseGenre = genreId != null && tagRepository.countUserUses(userId, tagId, genreId) == 0;
		tagRepository.addTrackTag(userId, trackId, tagId);
		tagRepository.applyStats(tagId, null, 1, firstUseAll ? 1 : 0);
		if (genreId != null) {
			tagRepository.applyStats(tagId, genreId, 1, firstUseGenre ? 1 : 0);
		}
	}

	private void removeWithStats(Long userId, Long trackId, Long tagId, Long genreId) {
		tagRepository.removeTrackTag(userId, trackId, tagId);
		boolean lastUseAll = tagRepository.countUserUses(userId, tagId, null) == 0;
		tagRepository.applyStats(tagId, null, -1, lastUseAll ? -1 : 0);
		if (genreId != null) {
			boolean lastUseGenre = tagRepository.countUserUses(userId, tagId, genreId) == 0;
			tagRepository.applyStats(tagId, genreId, -1, lastUseGenre ? -1 : 0);
		}
	}
}
