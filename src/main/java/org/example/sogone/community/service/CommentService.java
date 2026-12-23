package org.example.sogone.community.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import org.example.sogone.community.dto.CommentCreateRequest;
import org.example.sogone.community.dto.CommentItem;
import org.example.sogone.community.dto.CommentSort;
import org.example.sogone.community.repository.CommentQuery;
import org.example.sogone.community.repository.CommentRepository;
import org.example.sogone.community.repository.CommentState;
import org.example.sogone.community.repository.PostRepository;
import org.example.sogone.community.repository.PostState;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.rating.dto.LikeResponse;
import org.example.sogone.user.service.UserRestrictionGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import org.example.sogone.notification.dto.NotificationType;
import org.example.sogone.notification.dto.TargetType;
import org.example.sogone.notification.service.NotificationService;

import lombok.RequiredArgsConstructor;

/** 댓글·대댓글 쓰기, 목록, 삭제, 좋아요 (API 문서 12-6 ~ 12-8) */
@Service
@RequiredArgsConstructor
public class CommentService {
	private final CommentRepository commentRepository;
	private final CommentQuery commentQuery;
	private final PostRepository postRepository;
	private final CatalogEnsureService catalogEnsureService;
	private final UserRestrictionGuard userRestrictionGuard;
	private final TransactionTemplate transactionTemplate;
	private final WriteRateLimiter writeRateLimiter;
	private final NotificationService notificationService;

	public PageResponse<CommentItem> getComments(Long postId, CommentSort sort, Long viewerId, int page, int size) {
		if (page < 0 || size < 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		postRepository.findState(postId, false)
			.filter(s -> s.isVisibleTo(viewerId))
			.orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
		int pageSize = Math.min(size, PageResponse.MAX_SIZE);
		List<Long> ids = commentQuery.findTopLevelIds(postId, sort, viewerId, page, pageSize);
		return PageResponse.of(commentQuery.threads(ids, viewerId), page, pageSize,
			commentQuery.countTopLevel(postId, viewerId));
	}

	/** 쓰기. 붙인 곡은 트랜잭션 밖에서 먼저 DB에 저장한다 */
	public CommentItem create(Long userId, Long postId, CommentCreateRequest request) {
		userRestrictionGuard.assertCanWrite(userId);
		writeRateLimiter.checkComment(userId);
		assertCommentable(postId);
		Long parentAuthorId = null;
		if (request.parentId() != null) {
			CommentState parent = commentRepository.findState(request.parentId())
				.filter(p -> p.postId().equals(postId) && !p.deleted())
				.orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));
			if (parent.parentId() != null) {
				throw new BusinessException(ErrorCode.INVALID_PARENT);   // 대댓글의 대댓글은 없음 (1단계만)
			}
			parentAuthorId = parent.userId();
		}
		Long replyTo = parentAuthorId;   // 람다에서 쓰려고 final로
		List<Long> trackIds = new ArrayList<>();
		if (request.trackAppleIds() != null) {
			for (String appleId : new LinkedHashSet<>(request.trackAppleIds())) {
				if (appleId == null || appleId.isBlank()) {
					throw new BusinessException(ErrorCode.INVALID_INPUT);
				}
				trackIds.add(catalogEnsureService.ensureTrack(appleId));
			}
		}

		Long commentId = transactionTemplate.execute(status -> {
			Long postAuthorId = assertCommentable(postId);
			Long id = commentRepository.insert(postId, userId, request.parentId(), request.body().strip());
			for (int i = 0; i < trackIds.size(); i++) {
				commentRepository.insertTrack(id, trackIds.get(i), i + 1);
			}
			commentRepository.addCommentCount(postId, 1);
			// 글 작성자에게, 대댓글이면 부모 댓글 작성자에게도 (같은 사람이면 한 번만, 자기 자신이면 없음)
			notificationService.notify(postAuthorId, NotificationType.COMMENT, userId, TargetType.POST, postId,
				"회원님의 글에 댓글을 남겼어요");
			if (replyTo != null && !replyTo.equals(postAuthorId)) {
				notificationService.notify(replyTo, NotificationType.COMMENT, userId, TargetType.POST, postId,
					"회원님의 댓글에 답글을 남겼어요");
			}
			return id;
		});
		return commentQuery.one(commentId, userId);
	}

	/** 삭제: deleted_at 기록, 글의 댓글 수 -1. 남의 댓글이면 403 */
	@Transactional
	public void delete(Long userId, Long commentId) {
		CommentState state = commentRepository.findState(commentId)
			.filter(s -> !s.deleted())
			.orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));
		if (!state.userId().equals(userId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		if (commentRepository.softDelete(commentId)) {
			commentRepository.addCommentCount(state.postId(), -1);
		}
	}

	@Transactional
	public LikeResponse like(Long userId, Long commentId) {
		userRestrictionGuard.assertCanWrite(userId);
		Long authorId = assertLikable(commentId);
		if (commentRepository.like(commentId, userId)) {
			notificationService.notify(authorId, NotificationType.COMMENT_LIKE, userId, TargetType.COMMENT, commentId,
				"회원님의 댓글을 좋아해요");
		}
		return new LikeResponse(commentRepository.likeCount(commentId), true);
	}

	@Transactional
	public LikeResponse unlike(Long userId, Long commentId) {
		userRestrictionGuard.assertCanWrite(userId);
		assertLikable(commentId);
		commentRepository.unlike(commentId, userId);
		return new LikeResponse(commentRepository.likeCount(commentId), false);
	}

	/** 삭제·블라인드된 글에는 댓글을 달 수 없다 (404) */
	private Long assertCommentable(Long postId) {
		return postRepository.findState(postId, false)
			.filter(s -> !s.deleted() && "NORMAL".equals(s.status()))
			.orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND))
			.userId();
	}

	/** 삭제·블라인드된 댓글이나 보이지 않는 글의 댓글은 404 */
	private Long assertLikable(Long commentId) {
		CommentState state = commentRepository.findState(commentId)
			.filter(CommentState::isActive)
			.orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));
		PostState post = postRepository.findState(state.postId(), false).orElseThrow();
		if (post.deleted() || !"NORMAL".equals(post.status())) {
			throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
		}
		return state.userId();
	}
}
