package org.example.sogone.tag.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.rating.repository.RatingTarget;
import org.example.sogone.rating.repository.ReviewRepository;
import org.example.sogone.tag.dto.TagChip;
import org.example.sogone.tag.dto.TagTrackItem;
import org.example.sogone.tag.repository.TagQueryRepository;
import org.example.sogone.tag.repository.TagRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** 리뷰 쓰기 추천 칩·자동완성·태그의 곡 (API 문서 7-1, 7-3) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TagQueryService {
	public static final int CHIP_COUNT = 30;
	public static final int AUTOCOMPLETE_COUNT = 10;
	private static final int CANDIDATES_PER_SOURCE = 100;   // 칩에 못 나오는 태그를 걸러도 앞 순서가 차도록 넉넉히

	private final TagQueryRepository tagQueryRepository;
	private final TagRepository tagRepository;
	private final ReviewRepository reviewRepository;

	/**
	 * 추천 칩 최대 30개: ① 이 곡에 다른 사람이 많이 단 태그 → ② 곡 대표 장르의 인기 태그 → ③ 내가 자주 쓰는 태그
	 * → ④ 남은 자리는 공식 태그. DB에 없는 곡이면 ①② 없이 ③④만 (Apple을 부르지 않는다)
	 */
	public List<TagChip> suggestions(Long userId, String trackAppleId) {
		Set<Long> ordered = new LinkedHashSet<>();
		Optional<Long> trackId = trackAppleId == null ? Optional.empty()
			: reviewRepository.findTargetId(RatingTarget.TRACK, trackAppleId);
		trackId.ifPresent(id -> {
			ordered.addAll(tagQueryRepository.topTagIdsOnTrack(id, userId, CANDIDATES_PER_SOURCE));
			tagRepository.findPrimaryGenreId(id).ifPresent(genreId ->
				ordered.addAll(tagQueryRepository.topTagIdsInGenre(genreId, CANDIDATES_PER_SOURCE)));
		});
		ordered.addAll(tagQueryRepository.topTagIdsOfUser(userId, CANDIDATES_PER_SOURCE));
		ordered.addAll(tagQueryRepository.topOfficialTagIds(CHIP_COUNT));

		Map<Long, TagChip> eligible = tagQueryRepository.findChipEligible(ordered);
		List<TagChip> chips = new ArrayList<>();
		for (Long id : ordered) {
			TagChip chip = eligible.get(id);
			if (chip != null && chips.size() < CHIP_COUNT) {
				chips.add(chip);
			}
		}
		return chips;
	}

	/** 자동완성 최대 10개. q는 태그 이름 규칙으로 정리한 뒤 앞부분 일치 */
	public List<TagChip> autocomplete(String q) {
		String name = TagNameNormalizer.normalize(q);
		String escaped = name.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		return tagQueryRepository.autocomplete(escaped + "%", AUTOCOMPLETE_COUNT);
	}

	/** 활성 태그 하나. 없거나 숨김·은퇴 태그면 404 TAG_NOT_FOUND */
	public TagChip getTag(Long tagId) {
		return tagQueryRepository.findActiveTag(tagId)
			.orElseThrow(() -> new BusinessException(ErrorCode.TAG_NOT_FOUND));
	}

	public PageResponse<TagTrackItem> tagTracks(Long tagId, int page, int size) {
		if (page < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		getTag(tagId);
		int safeSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
		return PageResponse.of(tagQueryRepository.findTagTracks(tagId, safeSize, (long)page * safeSize),
			page, safeSize, tagQueryRepository.countTagTracks(tagId));
	}
}
