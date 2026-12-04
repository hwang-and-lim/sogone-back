package org.example.sogone.taste.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.example.sogone.taste.TasteWeights;
import org.example.sogone.taste.repository.TasteProfileRepository;
import org.example.sogone.taste.repository.TasteProfileRepository.Feature;
import org.example.sogone.taste.repository.TasteProfileRepository.RatingRow;
import org.example.sogone.taste.repository.TasteProfileRepository.Signal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 취향 프로필 계산.
 * 곡마다 신호 가중치(별점·들어볼래요·관심 없어요·글 좋아요·추천 글)를 합치고,
 * 그 곡의 장르·아티스트·태그·연대 특성에 나눠 더한 뒤 차원별로 비중(절댓값 합 1)으로 요약한다.
 * 음수는 싫어하는 쪽 비중이다
 */
@Service
@RequiredArgsConstructor
public class TasteProfileService {
	static final List<String> DIMENSIONS = List.of("genre", "tag", "artist", "decade");

	private final TasteProfileRepository tasteProfileRepository;
	private final ObjectMapper objectMapper;

	@Transactional
	public void recompute(Long userId) {
		List<RatingRow> ratings = tasteProfileRepository.findRatings(userId);
		Double average = ratings.isEmpty() ? null
			: ratings.stream().mapToInt(RatingRow::score).average().orElseThrow();

		Map<Long, Double> trackWeights = new HashMap<>();
		for (RatingRow rating : ratings) {
			trackWeights.merge(rating.trackId(),
				TasteWeights.ratingSignal(rating.score(), average, ratings.size(), rating.hasReview()), Double::sum);
		}
		for (Signal signal : tasteProfileRepository.findBehaviorSignals(userId)) {
			trackWeights.merge(signal.trackId(), signal.weight(), Double::sum);
		}

		Map<String, Map<String, Double>> sums = new HashMap<>();
		DIMENSIONS.forEach(dim -> sums.put(dim, new HashMap<>()));
		for (Feature feature : tasteProfileRepository.findFeatures(trackWeights.keySet())) {
			double weight = trackWeights.get(feature.trackId());
			if (weight != 0) {
				sums.get(feature.dim()).merge(feature.key(), weight * feature.weight(), Double::sum);
			}
		}
		for (String tagId : tasteProfileRepository.findOwnTagIds(userId)) {
			sums.get("tag").merge(tagId, TasteWeights.OWN_TAG, Double::sum);
		}

		tasteProfileRepository.upsert(userId, json(summarize(sums.get("genre"))), json(summarize(sums.get("tag"))),
			json(summarize(sums.get("artist"))), json(summarize(sums.get("decade"))),
			average == null ? null : BigDecimal.valueOf(average).setScale(2, RoundingMode.HALF_UP).doubleValue());
	}

	/** 절댓값 큰 순 상위 20개, 절댓값 합이 1이 되도록 나눈 비중 (소수 넷째 자리) */
	static Map<String, Double> summarize(Map<String, Double> sums) {
		List<Map.Entry<String, Double>> top = sums.entrySet().stream()
			.filter(e -> Math.abs(e.getValue()) > 1e-9)
			.sorted(Comparator.comparingDouble((Map.Entry<String, Double> e) -> -Math.abs(e.getValue()))
				.thenComparing(Map.Entry::getKey))
			.limit(TasteWeights.PROFILE_TOP)
			.toList();
		double total = top.stream().mapToDouble(e -> Math.abs(e.getValue())).sum();
		Map<String, Double> result = new LinkedHashMap<>();
		for (Map.Entry<String, Double> e : top) {
			result.put(e.getKey(),
				BigDecimal.valueOf(e.getValue() / total).setScale(4, RoundingMode.HALF_UP).doubleValue());
		}
		return result;
	}

	private String json(Map<String, Double> weights) {
		return objectMapper.writeValueAsString(weights);
	}

	/** 새벽 배치용: 대상 사용자 id */
	public List<Long> findTargets() {
		return tasteProfileRepository.findUsersWithSignals();
	}
}
