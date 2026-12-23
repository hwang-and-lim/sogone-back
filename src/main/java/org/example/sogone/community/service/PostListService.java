package org.example.sogone.community.service;

import java.util.List;

import org.example.sogone.community.dto.PostCard;
import org.example.sogone.community.dto.PostListCondition;
import org.example.sogone.community.dto.PostPeriod;
import org.example.sogone.community.dto.PostSort;
import org.example.sogone.community.dto.PostType;
import org.example.sogone.community.repository.PostCardQuery;
import org.example.sogone.community.repository.PostLikeRepository;
import org.example.sogone.community.repository.PostListQuery;
import org.example.sogone.community.repository.PostRepository;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.rating.dto.LikeResponse;
import org.example.sogone.tag.service.TagNameNormalizer;
import org.example.sogone.user.service.UserRestrictionGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.notification.service.NotificationService;

import lombok.RequiredArgsConstructor;

/** 글 목록(필터·정렬)과 글 좋아요 (API 문서 12-1, 12-5) */
@Service
@RequiredArgsConstructor
public class PostListService {
	public static final String FAVORITES = "favorites";

	private final PostListQuery postListQuery;
	private final PostCardQuery postCardQuery;
	private final PostRepository postRepository;
	private final PostLikeRepository postLikeRepository;
	private final UserRestrictionGuard userRestrictionGuard;
	private final NotificationService notificationService;

	public PageResponse<PostCard> getPosts(PostType type, String genre, PostSort sort, PostPeriod period, String tag,
		Integer decade, Long viewerId, int page, int size) {
		if (page < 0 || size < 1 || decade != null && (decade % 10 != 0 || decade < 1900 || decade > 2100)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (viewerId == null && (sort == PostSort.TASTE || FAVORITES.equals(genre))) {
			throw new BusinessException(ErrorCode.UNAUTHORIZED);   // 내 취향·즐겨찾는 장르는 로그인 필요
		}
		int pageSize = Math.min(size, PageResponse.MAX_SIZE);

		List<Long> genreIds = null;
		if (FAVORITES.equals(genre)) {
			genreIds = postListQuery.findFavoriteGenreIds(viewerId);
		} else if (genre != null && !genre.isBlank()) {
			genreIds = postListQuery.findGenreWithChildren(genre)
				.orElseThrow(() -> new BusinessException(ErrorCode.GENRE_NOT_FOUND));
		}
		Long tagId = null;
		if (tag != null && !tag.isBlank()) {
			tagId = postListQuery.findCanonicalTagId(TagNameNormalizer.normalize(tag)).orElse(null);
			if (tagId == null) {
				return PageResponse.of(List.of(), page, pageSize, 0);   // 없는 태그 → 빈 목록
			}
		}
		if (genreIds != null && genreIds.isEmpty()) {
			return PageResponse.of(List.of(), page, pageSize, 0);   // 즐겨찾는 장르가 없음
		}

		PostListCondition condition = new PostListCondition(type, genreIds, tagId, decade, sort, period);
		List<Long> ids = postListQuery.findIds(condition, viewerId, page, pageSize);
		return PageResponse.of(postCardQuery.cards(ids, viewerId), page, pageSize,
			postListQuery.count(condition, viewerId));
	}

	@Transactional
	public LikeResponse like(Long userId, Long postId) {
		userRestrictionGuard.assertCanWrite(userId);
		Long authorId = assertLikable(postId);
		if (postLikeRepository.like(postId, userId)) {
			notificationService.notify(authorId, NotificationType.POST_LIKE, userId, TargetType.POST, postId,
				"회원님의 글을 좋아해요");
		}
		return new LikeResponse(postLikeRepository.likeCount(postId), true);
	}

	@Transactional
	public LikeResponse unlike(Long userId, Long postId) {
		userRestrictionGuard.assertCanWrite(userId);
		assertLikable(postId);
		postLikeRepository.unlike(postId, userId);
		return new LikeResponse(postLikeRepository.likeCount(postId), false);
	}

	/** 삭제·블라인드·운영자 삭제된 글은 404. @return 글 작성자 id */
	private Long assertLikable(Long postId) {
		return postRepository.findState(postId, false)
			.filter(s -> !s.deleted() && "NORMAL".equals(s.status()))
			.orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND))
			.userId();
	}
}
