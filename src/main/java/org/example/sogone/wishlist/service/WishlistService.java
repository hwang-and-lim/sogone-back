package org.example.sogone.wishlist.service;

import java.util.List;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.wishlist.dto.ListenEventRequest;
import org.example.sogone.wishlist.dto.WishlistAddRequest;
import org.example.sogone.wishlist.dto.WishlistFilter;
import org.example.sogone.wishlist.dto.WishlistItem;
import org.example.sogone.wishlist.dto.WishlistSource;
import org.example.sogone.wishlist.repository.WishlistRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/** 들어볼래요 (API 문서 8-1)·듣기 기록 (15장) */
@Service
@RequiredArgsConstructor
public class WishlistService {
	public static final int MAX_BATCH = 50;

	private final WishlistRepository wishlistRepository;
	private final CatalogEnsureService catalogEnsureService;
	private final TransactionTemplate transactionTemplate;

	/** 담기. DB에 없는 곡은 Apple에서 받아 먼저 저장. 이미 담겨 있으면 그대로 성공 */
	public void add(Long userId, String appleId, WishlistAddRequest request) {
		Long trackId = catalogEnsureService.ensureTrack(appleId);
		String source = request.source() == null ? null : request.source().name();
		transactionTemplate.executeWithoutResult(status -> {
			if (wishlistRepository.add(userId, trackId, source) && request.postId() != null
				&& request.source() == WishlistSource.COMMUNITY) {
				wishlistRepository.incrementPostWishlistCount(request.postId());
			}
		});
	}

	/** 빼기. 담겨 있지 않았거나 DB에 없는 곡이어도 성공 */
	@Transactional
	public void remove(Long userId, String appleId) {
		wishlistRepository.findTrackId(appleId).ifPresent(trackId -> wishlistRepository.remove(userId, trackId));
	}

	@Transactional(readOnly = true)
	public PageResponse<WishlistItem> getItems(Long userId, WishlistFilter filter, int page, int size) {
		if (page < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int safeSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
		return PageResponse.of(wishlistRepository.findItems(userId, filter, safeSize, (long)page * safeSize),
			page, safeSize, wishlistRepository.count(userId, filter));
	}

	/**
	 * 듣기 기록 여러 개 (최대 50). 바로가기를 누른 곡은 들어볼래요에 자동으로 담는다
	 * (source = AUTO_OUTBOUND, 이미 평가한 곡·DB에 없는 곡은 제외 — Apple을 부르지 않는다)
	 */
	@Transactional
	public void record(Long userId, List<ListenEventRequest> events, String platform) {
		if (events.isEmpty() || events.size() > MAX_BATCH) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		for (ListenEventRequest e : events) {
			if (e.eventType() == ListenEventRequest.EventType.OUTBOUND_CLICK && e.service() == null) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
		}
		for (ListenEventRequest e : events) {
			Long trackId = wishlistRepository.findTrackId(e.appleId()).orElse(null);
			wishlistRepository.saveListenEvent(userId, trackId, e.appleId(), e.eventType().name(),
				e.service() == null ? null : e.service().name(), e.screen() == null ? null : e.screen().name(), platform);
			if (trackId != null && e.eventType() == ListenEventRequest.EventType.OUTBOUND_CLICK
				&& !wishlistRepository.hasRated(userId, trackId)) {
				wishlistRepository.add(userId, trackId, WishlistSource.AUTO_OUTBOUND.name());
			}
		}
	}
}
