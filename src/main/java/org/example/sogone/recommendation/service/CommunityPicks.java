package org.example.sogone.recommendation.service;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.example.sogone.community.dto.PostListCondition;
import org.example.sogone.community.dto.PostPeriod;
import org.example.sogone.community.dto.PostSort;
import org.example.sogone.community.dto.PostType;
import org.example.sogone.community.repository.PostCardQuery;
import org.example.sogone.community.repository.PostListQuery;
import org.example.sogone.recommendation.RecWeights;
import org.example.sogone.recommendation.dto.HomeSection;
import org.example.sogone.recommendation.dto.RecSection;
import org.example.sogone.recommendation.repository.CandidateRepository;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 홈 커뮤니티: 내 즐겨찾는 장르의 이번 주 인기 추천 글 (hot_score).
 * 글 id 목록만 사용자별로 1시간 캐시하고, 카드(좋아요 수·내 좋아요 등)는 매번 새로 읽는다.
 * 즐겨찾는 장르가 없으면 전체 장르. Redis 오류면 캐시 없이 조회
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CommunityPicks {
	static final Duration TTL = Duration.ofHours(1);
	static final String TITLE = "커뮤니티 인기 추천";

	private final PostListQuery postListQuery;
	private final PostCardQuery postCardQuery;
	private final CandidateRepository candidateRepository;
	private final StringRedisTemplate redisTemplate;

	/** @param refresh true면 캐시를 무시하고 다시 계산 (섹션 새로고침) */
	public HomeSection section(Long userId, boolean refresh) {
		List<Long> ids = refresh ? null : cached(userId);
		if (ids == null) {
			ids = load(userId);
			store(userId, ids);
		}
		return new HomeSection(RecSection.COMMUNITY, TITLE, null, null, null, postCardQuery.cards(ids, userId));
	}

	private List<Long> load(Long userId) {
		List<Long> genres = candidateRepository.findFavoriteGenreIdsWithChildren(userId);
		PostListCondition condition = new PostListCondition(PostType.RECOMMEND, genres.isEmpty() ? null : genres,
			null, null, PostSort.HOT, PostPeriod.WEEK);
		return postListQuery.findIds(condition, userId, 0, RecWeights.COMMUNITY_SIZE);
	}

	private static String key(Long userId) {
		return "home:community:" + userId;
	}

	private List<Long> cached(Long userId) {
		try {
			String value = redisTemplate.opsForValue().get(key(userId));
			if (value == null) {
				return null;
			}
			return value.isEmpty() ? List.of() : Arrays.stream(value.split(",")).map(Long::valueOf).toList();
		} catch (DataAccessException e) {
			log.warn("홈 커뮤니티 캐시 읽기 실패: {}", e.getMessage());
			return null;
		}
	}

	private void store(Long userId, List<Long> ids) {
		try {
			redisTemplate.opsForValue().set(key(userId),
				ids.stream().map(String::valueOf).collect(Collectors.joining(",")), TTL);
		} catch (DataAccessException e) {
			log.warn("홈 커뮤니티 캐시 저장 실패: {}", e.getMessage());
		}
	}
}
