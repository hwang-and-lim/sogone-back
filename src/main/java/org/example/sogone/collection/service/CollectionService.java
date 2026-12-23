package org.example.sogone.collection.service;

import java.util.HashSet;
import java.util.List;

import org.example.sogone.collection.dto.CollectionCard;
import org.example.sogone.collection.dto.CollectionCreateRequest;
import org.example.sogone.collection.dto.CollectionDetail;
import org.example.sogone.collection.dto.CollectionSort;
import org.example.sogone.collection.dto.CollectionUpdateRequest;
import org.example.sogone.collection.repository.CollectionQuery;
import org.example.sogone.collection.repository.CollectionRepository;
import org.example.sogone.collection.repository.CollectionState;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.user.repository.UserRelationRepository;
import org.example.sogone.user.service.UserRestrictionGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/**
 * 컬렉션 (API 문서 10장). 곡을 담을 때 DB에 없는 곡은 트랜잭션 밖에서 먼저 저장하고,
 * 담기·빼기·순서는 컬렉션 행을 잠가(FOR UPDATE) position·item_count가 동시에 꼬이지 않게 한다
 */
@Service
@RequiredArgsConstructor
public class CollectionService {
	public static final int MAX_COLLECTIONS = 100;
	public static final int MAX_ITEMS = 200;

	private final CollectionRepository collectionRepository;
	private final CollectionQuery collectionQuery;
	private final CatalogEnsureService catalogEnsureService;
	private final UserRestrictionGuard userRestrictionGuard;
	private final UserRelationRepository userRelationRepository;
	private final TransactionTemplate transactionTemplate;

	public CollectionDetail create(Long userId, CollectionCreateRequest request) {
		userRestrictionGuard.assertCanWrite(userId);
		String first = request.firstTrackAppleId();
		Long trackId = first == null || first.isBlank() ? null : catalogEnsureService.ensureTrack(first);

		Long id = transactionTemplate.execute(status -> {
			if (collectionRepository.countActive(userId) >= MAX_COLLECTIONS) {
				throw new BusinessException(ErrorCode.COLLECTION_LIMIT);
			}
			Long created = collectionRepository.insert(userId, request.title().strip(), blankToNull(request.description()),
				request.isPublic() == null || request.isPublic());
			if (trackId != null) {
				collectionRepository.addItem(created, trackId);
			}
			return created;
		});
		return collectionQuery.detail(id, userId).orElseThrow();
	}

	@Transactional
	public CollectionDetail update(Long userId, Long id, CollectionUpdateRequest request) {
		findMine(id, userId, true);
		if (request.title() != null && request.title().isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		collectionRepository.update(id, request.title() == null ? null : request.title().strip(),
			request.description() == null ? null : request.description().strip(), request.isPublic());
		return collectionQuery.detail(id, userId).orElseThrow();
	}

	@Transactional
	public void delete(Long userId, Long id) {
		findMine(id, userId, true);
		collectionRepository.softDelete(id);
	}

	public void addItem(Long userId, Long id, String appleId) {
		findMine(id, userId, false);   // Apple 호출 전에 권한부터 확인
		Long trackId = catalogEnsureService.ensureTrack(appleId);
		transactionTemplate.executeWithoutResult(status -> {
			CollectionState state = findMine(id, userId, true);
			if (state.itemCount() >= MAX_ITEMS) {
				throw new BusinessException(ErrorCode.COLLECTION_FULL);
			}
			if (!collectionRepository.addItem(id, trackId)) {
				throw new BusinessException(ErrorCode.ALREADY_IN_COLLECTION);
			}
		});
	}

	/** 빼기. 담겨 있지 않은 곡이어도 204 */
	@Transactional
	public void removeItem(Long userId, Long id, String appleId) {
		findMine(id, userId, true);
		collectionRepository.findTrackId(appleId).ifPresent(trackId -> collectionRepository.removeItem(id, trackId));
	}

	/** 순서 바꾸기. 보낸 목록이 현재 곡과 (순서 빼고) 정확히 같아야 한다 */
	@Transactional
	public void reorder(Long userId, Long id, List<String> appleIds) {
		findMine(id, userId, true);
		List<String> current = collectionRepository.findItemAppleIds(id);
		if (appleIds.size() != current.size() || new HashSet<>(appleIds).size() != appleIds.size()
			|| !new HashSet<>(current).equals(new HashSet<>(appleIds))) {
			throw new BusinessException(ErrorCode.ORDER_MISMATCH);
		}
		collectionRepository.reorder(id, appleIds);
	}

	public CollectionDetail getDetail(Long id, Long viewerId) {
		collectionRepository.findState(id, false)
			.filter(s -> s.isVisibleTo(viewerId))
			.orElseThrow(() -> new BusinessException(ErrorCode.COLLECTION_NOT_FOUND));
		return collectionQuery.detail(id, viewerId).orElseThrow();
	}

	public List<CollectionCard> getMine(Long userId, String containsTrack) {
		String track = containsTrack == null || containsTrack.isBlank() ? null : containsTrack;
		return collectionQuery.cards(collectionQuery.findMineIds(userId), track);
	}

	public PageResponse<CollectionCard> explore(CollectionSort sort, Long viewerId, int page, int size) {
		int pageSize = pageSize(page, size);
		return PageResponse.of(collectionQuery.cards(collectionQuery.findExploreIds(sort, viewerId, page, pageSize), null),
			page, pageSize, collectionQuery.countExplore(viewerId));
	}

	public PageResponse<CollectionCard> getUserCollections(Long userId, Long viewerId, int page, int size) {
		int pageSize = pageSize(page, size);
		if (!userRelationRepository.isActiveUser(userId)) {
			throw new BusinessException(ErrorCode.USER_NOT_FOUND);
		}
		return PageResponse.of(collectionQuery.cards(collectionQuery.findUserIds(userId, viewerId, page, pageSize), null),
			page, pageSize, collectionQuery.countUser(userId, viewerId));
	}

	/* ========================= 내부 ========================= */

	/** 내 컬렉션인지 확인. 없거나 삭제됐으면 404, 남의 것이면 403 */
	private CollectionState findMine(Long id, Long userId, boolean forUpdate) {
		CollectionState state = collectionRepository.findState(id, forUpdate)
			.filter(s -> !s.deleted())
			.orElseThrow(() -> new BusinessException(ErrorCode.COLLECTION_NOT_FOUND));
		if (!state.isOwnedBy(userId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		return state;
	}

	private static int pageSize(int page, int size) {
		if (page < 0 || size < 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return Math.min(size, PageResponse.MAX_SIZE);
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
