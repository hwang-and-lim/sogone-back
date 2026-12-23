package org.example.sogone.community.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.example.sogone.community.dto.AttachmentRequest;
import org.example.sogone.community.dto.PostCard;
import org.example.sogone.community.dto.PostCreateRequest;
import org.example.sogone.community.dto.PostDetail;
import org.example.sogone.community.dto.PostType;
import org.example.sogone.community.dto.PostUpdateRequest;
import org.example.sogone.community.repository.PostCardQuery;
import org.example.sogone.community.repository.PostRepository;
import org.example.sogone.community.repository.PostState;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.tag.repository.TagRepository;
import org.example.sogone.tag.service.TagNameNormalizer;
import org.example.sogone.user.repository.UserRelationRepository;
import org.example.sogone.user.service.UserRestrictionGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/**
 * 커뮤니티 글쓰기·상세·수정·삭제 (API 문서 12-2 ~ 12-4).
 * 첨부한 곡·앨범은 트랜잭션 밖에서 먼저 DB에 저장하고(Apple 호출 중 트랜잭션을 잡지 않게), 글 저장은 한 트랜잭션으로 한다
 */
@Service
@RequiredArgsConstructor
public class PostService {
	public static final int MAX_TAGS = 5;

	private final PostRepository postRepository;
	private final PostCardQuery postCardQuery;
	private final TagRepository tagRepository;
	private final CatalogEnsureService catalogEnsureService;
	private final UserRestrictionGuard userRestrictionGuard;
	private final UserRelationRepository userRelationRepository;
	private final TransactionTemplate transactionTemplate;
	private final WriteRateLimiter writeRateLimiter;

	/** DB id로 바꾼 첨부 (trackId·albumId 중 하나만) */
	private record Resolved(Long trackId, Long albumId) {
	}

	public PostDetail create(Long userId, PostCreateRequest request) {
		userRestrictionGuard.assertCanWrite(userId);
		writeRateLimiter.checkPost(userId);
		List<AttachmentRequest> attachments = request.attachments() == null ? List.of() : request.attachments();
		validateAttachments(request.type(), attachments);
		List<String> tagNames = normalizeTags(request.tags());
		List<Resolved> resolved = resolve(attachments);

		Long postId = transactionTemplate.execute(status -> {
			Long genreId = request.genreId();
			boolean genreAuto = genreId == null;
			if (genreAuto) {
				genreId = autoGenre(resolved);
			} else {
				assertActiveGenre(genreId);
			}
			Long id = postRepository.insert(userId, request.type(), genreId, genreAuto,
				request.title().strip(), request.body().strip());
			saveAttachments(id, userId, resolved);
			saveTags(id, userId, tagNames);
			if (request.type() == PostType.RECOMMEND) {
				postRepository.addRecommendedTracks(userId, trackCount(resolved));
			}
			return id;
		});
		return postCardQuery.detail(postId, userId).orElseThrow();
	}

	public PostDetail getDetail(Long postId, Long viewerId) {
		postRepository.findState(postId, false)
			.filter(s -> s.isVisibleTo(viewerId))
			.orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
		return postCardQuery.detail(postId, viewerId).orElseThrow();
	}

	public PostDetail update(Long userId, Long postId, PostUpdateRequest request) {
		userRestrictionGuard.assertCanWrite(userId);
		PostState before = findMine(postId, userId, false);   // Apple 호출 전에 권한부터 확인
		if (request.title() != null && request.title().isBlank() || request.body() != null && request.body().isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (request.attachments() != null) {
			validateAttachments(before.type(), request.attachments());
		}
		List<String> tagNames = request.tags() == null ? null : normalizeTags(request.tags());
		List<Resolved> resolved = request.attachments() == null ? null : resolve(request.attachments());

		transactionTemplate.executeWithoutResult(status -> {
			PostState state = findMine(postId, userId, true);
			Long genreId = request.genreId();
			Boolean genreAuto = null;
			if (genreId != null) {
				assertActiveGenre(genreId);
				genreAuto = false;
			} else if (resolved != null && !resolved.isEmpty() && state.genreAuto()) {
				genreId = autoGenre(resolved);   // 자동 지정 글은 첨부가 바뀌면 장르도 다시 고른다
			}

			if (resolved != null) {
				int beforeTracks = postRepository.countTrackAttachments(postId);
				postRepository.deleteAttachments(postId);
				saveAttachments(postId, userId, resolved);
				if (state.type() == PostType.RECOMMEND) {
					postRepository.addRecommendedTracks(userId, trackCount(resolved) - beforeTracks);
				}
			}
			if (tagNames != null) {
				postRepository.deleteTags(postId);
				saveTags(postId, userId, tagNames);
			}
			postRepository.update(postId, strip(request.title()), strip(request.body()), genreId, genreAuto);
		});
		return postCardQuery.detail(postId, userId).orElseThrow();
	}

	/** 삭제: deleted_at만 기록한다 (댓글은 그대로, 글이 안 보이니 함께 안 보임) */
	public void delete(Long userId, Long postId) {
		findMine(postId, userId, false);
		postRepository.softDelete(postId);
	}

	public PageResponse<PostCard> getUserPosts(Long userId, Long viewerId, int page, int size) {
		if (page < 0 || size < 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (!userRelationRepository.isActiveUser(userId)) {
			throw new BusinessException(ErrorCode.USER_NOT_FOUND);
		}
		int pageSize = Math.min(size, PageResponse.MAX_SIZE);
		List<Long> ids = postCardQuery.findUserPostIds(userId, viewerId, page, pageSize);
		return PageResponse.of(postCardQuery.cards(ids, viewerId), page, pageSize,
			postCardQuery.countUserPosts(userId, viewerId));
	}

	/** 이 곡이 추천된 글 (곡 상세, API 문서 5-5). DB에 없는 곡이면 빈 목록 */
	public PageResponse<PostCard> getTrackPosts(String appleId, Long viewerId, int page, int size) {
		if (page < 0 || size < 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int pageSize = Math.min(size, PageResponse.MAX_SIZE);
		List<Long> ids = postCardQuery.findTrackPostIds(appleId, viewerId, page, pageSize);
		return PageResponse.of(postCardQuery.cards(ids, viewerId), page, pageSize,
			postCardQuery.countTrackPosts(appleId, viewerId));
	}

	/* ========================= 내부 ========================= */

	/** 내 글인지 확인. 없거나 삭제·운영자 삭제(REMOVED)된 글은 404, 남의 글은 403 */
	private PostState findMine(Long postId, Long userId, boolean forUpdate) {
		PostState state = postRepository.findState(postId, forUpdate)
			.filter(s -> !s.deleted() && !"REMOVED".equals(s.status()))
			.orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
		if (!state.isOwnedBy(userId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		return state;
	}

	/** RECOMMEND는 첨부 1개 이상. 한 항목에 곡·앨범 중 하나만 */
	private void validateAttachments(PostType type, List<AttachmentRequest> attachments) {
		if (type == PostType.RECOMMEND && attachments.isEmpty()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		for (AttachmentRequest a : attachments) {
			boolean hasTrack = a != null && a.trackAppleId() != null && !a.trackAppleId().isBlank();
			boolean hasAlbum = a != null && a.albumAppleId() != null && !a.albumAppleId().isBlank();
			if (hasTrack == hasAlbum) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
		}
	}

	private List<Resolved> resolve(List<AttachmentRequest> attachments) {
		List<Resolved> resolved = new ArrayList<>();
		for (AttachmentRequest a : attachments) {
			resolved.add(a.trackAppleId() != null && !a.trackAppleId().isBlank()
				? new Resolved(catalogEnsureService.ensureTrack(a.trackAppleId()), null)
				: new Resolved(null, catalogEnsureService.ensureAlbum(a.albumAppleId())));
		}
		return resolved;
	}

	private List<String> normalizeTags(List<String> rawNames) {
		if (rawNames == null) {
			return List.of();
		}
		Set<String> names = new LinkedHashSet<>();
		rawNames.forEach(raw -> names.add(TagNameNormalizer.normalize(raw)));
		if (names.size() > MAX_TAGS) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return List.copyOf(names);
	}

	/** 첫 첨부 곡의 대표 장르, 곡이 없으면 첫 앨범의 대표 장르. 첨부가 없으면 400 GENRE_REQUIRED */
	private Long autoGenre(List<Resolved> resolved) {
		return resolved.stream().filter(r -> r.trackId() != null).findFirst()
			.map(r -> postRepository.findTrackGenreId(r.trackId()))
			.or(() -> resolved.stream().findFirst().map(r -> postRepository.findAlbumGenreId(r.albumId())))
			.orElseThrow(() -> new BusinessException(ErrorCode.GENRE_REQUIRED));
	}

	private void assertActiveGenre(Long genreId) {
		if (!postRepository.isActiveGenre(genreId)) {
			throw new BusinessException(ErrorCode.GENRE_NOT_FOUND);
		}
	}

	private void saveAttachments(Long postId, Long userId, List<Resolved> resolved) {
		int position = 1;
		for (Resolved r : resolved) {
			Integer authorScore = postRepository.findAuthorScore(userId, r.trackId(), r.albumId()).orElse(null);
			postRepository.insertAttachment(postId, position++, r.trackId(), r.albumId(), authorScore);
		}
	}

	private void saveTags(Long postId, Long userId, List<String> names) {
		for (String name : names) {
			Long tagId = tagRepository.findOrCreate(name, userId);
			if (!tagRepository.isActive(tagId)) {
				throw new BusinessException(ErrorCode.INVALID_TAG);   // 운영자가 숨긴 태그
			}
			postRepository.insertTag(postId, tagId);
		}
	}

	private static int trackCount(List<Resolved> resolved) {
		return (int)resolved.stream().filter(r -> r.trackId() != null).count();
	}

	private static String strip(String value) {
		return value == null ? null : value.strip();
	}
}
