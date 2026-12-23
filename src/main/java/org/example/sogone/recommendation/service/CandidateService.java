package org.example.sogone.recommendation.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.example.sogone.recommendation.KoreanJosa;
import org.example.sogone.recommendation.RecWeights;
import org.example.sogone.recommendation.dto.RecSection;
import org.example.sogone.recommendation.repository.CandidateRepository;
import org.example.sogone.recommendation.repository.CandidateRepository.BaseRating;
import org.example.sogone.recommendation.repository.CandidateRepository.CandidateRow;
import org.example.sogone.recommendation.repository.CandidateRepository.PoolRow;
import org.example.sogone.recommendation.repository.RecommendationRepository;
import org.example.sogone.taste.repository.TasteProfileRepository;
import org.example.sogone.taste.repository.TasteProfileRepository.Feature;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 사용자 한 명의 추천 후보 계산 (FOR_YOU · SIMILAR_TO · GENRE).
 * 섹션마다 후보군을 모으고 → 취향 일치·유사도·품질·신선도로 점수를 매겨 → 상위 100개를 저장한다
 */
@Service
@RequiredArgsConstructor
public class CandidateService {
	static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final int REASON_MAX = 100;

	private final CandidateRepository candidateRepository;
	private final RecommendationRepository recommendationRepository;
	private final TasteProfileRepository tasteProfileRepository;
	private final ObjectMapper objectMapper;

	@Transactional
	public void rebuild(Long userId) {
		Map<String, Map<String, Double>> profile = loadProfile(userId);
		LocalDate today = LocalDate.now(ZONE);
		Set<Long> followed = new HashSet<>(candidateRepository.findFollowedArtistIds(userId));
		Set<Long> favoriteGenres = new HashSet<>(candidateRepository.findFavoriteGenreIdsWithChildren(userId));

		Set<Long> artistIds = new HashSet<>(followed);
		artistIds.addAll(positiveKeys(profile.get("artist")));
		Set<Long> genreIds = new HashSet<>(favoriteGenres);
		genreIds.addAll(positiveKeys(profile.get("genre")));

		List<PoolRow> forYou = candidateRepository.forYouPool(userId, artistIds, genreIds);
		Optional<BaseRating> base = candidateRepository.findSimilarBase(userId);
		List<PoolRow> similarTo = base.map(b -> candidateRepository.similarToPool(userId, b.trackId()))
			.orElse(List.of());
		Optional<Long> genre = candidateRepository.findRecentFavoriteGenre(userId);
		List<PoolRow> genrePool = genre.map(g -> candidateRepository.genrePool(userId, g)).orElse(List.of());

		Set<Long> trackIds = new HashSet<>();
		List.of(forYou, similarTo, genrePool).forEach(pool -> pool.forEach(row -> trackIds.add(row.trackId())));
		Map<Long, List<Feature>> features = new HashMap<>();
		for (Feature feature : tasteProfileRepository.findFeatures(trackIds)) {
			features.computeIfAbsent(feature.trackId(), id -> new ArrayList<>()).add(feature);
		}
		Map<Long, String> genreNames = recommendationRepository.findGenreNames(genreIds);

		List<CandidateRow> rows = new ArrayList<>();
		rows.addAll(top(forYou, row -> {
			List<Feature> trackFeatures = features.getOrDefault(row.trackId(), List.of());
			return candidate(RecSection.FOR_YOU, row, profile, trackFeatures, today,
				forYouReason(row, trackFeatures, profile, followed, favoriteGenres, genreNames), null, null);
		}));
		base.ifPresent(b -> rows.addAll(top(similarTo, row -> candidate(RecSection.SIMILAR_TO, row, profile,
			features.getOrDefault(row.trackId(), List.of()), today,
			new Reason("SIMILAR_TRACK", "「" + b.title() + "」" + KoreanJosa.pick(b.title(), "과", "와") + " 비슷해요"), b.trackId(), null))));
		genre.ifPresent(g -> {
			String name = recommendationRepository.findGenre(g).map(RecommendationRepository.GenreInfo::name)
				.orElse("");
			rows.addAll(top(genrePool, row -> candidate(RecSection.GENRE, row, profile,
				features.getOrDefault(row.trackId(), List.of()), today,
				new Reason("GENRE", name + "에서 평이 좋은 곡"), null, g)));
		});

		candidateRepository.replace(userId, System.currentTimeMillis(), RecWeights.ALGORITHM, rows);
	}

	public boolean isOnboarded(Long userId) {
		return recommendationRepository.findUser(userId).map(RecommendationRepository.HomeUser::onboarded)
			.orElse(false);
	}

	/** 새벽 배치 대상 */
	public List<Long> findTargets() {
		return candidateRepository.findOnboardedUsers();
	}

	private record Reason(String type, String text) {
	}

	private static List<CandidateRow> top(List<PoolRow> pool, Function<PoolRow, CandidateRow> toCandidate) {
		return pool.stream().map(toCandidate)
			.sorted(Comparator.comparingDouble(CandidateRow::score).reversed())
			.limit(RecWeights.CANDIDATES_PER_SECTION)
			.toList();
	}

	private static CandidateRow candidate(RecSection section, PoolRow row, Map<String, Map<String, Double>> profile,
		List<Feature> features, LocalDate today, Reason reason, Long reasonTrackId, Long reasonGenreId) {
		double score = RecWeights.score(tasteMatch(profile, features), row.sim(),
			RecWeights.quality(row.ratingCount(), row.ratingSum()), RecWeights.freshness(row.releaseDate(), today));
		return new CandidateRow(section, row.trackId(), score, reason.type(), reasonTrackId, reasonGenreId,
			truncate(reason.text()));
	}

	/** 곡 특성마다 프로필 비중을 더한 값 (0~1로 자름) */
	static double tasteMatch(Map<String, Map<String, Double>> profile, List<Feature> features) {
		double sum = 0;
		for (Feature feature : features) {
			sum += profile.getOrDefault(feature.dim(), Map.of()).getOrDefault(feature.key(), 0.0) * feature.weight();
		}
		return RecWeights.clamp(sum);
	}

	private static Reason forYouReason(PoolRow row, List<Feature> features, Map<String, Map<String, Double>> profile,
		Set<Long> followed, Set<Long> favoriteGenres, Map<Long, String> genreNames) {
		Map<String, Double> artists = profile.getOrDefault("artist", Map.of());
		boolean likedArtist = features.stream().filter(f -> f.dim().equals("artist"))
			.anyMatch(f -> artists.getOrDefault(f.key(), 0.0) > 0 || followed.contains(Long.valueOf(f.key())));
		if (likedArtist) {
			return new Reason("ARTIST", "좋아하는 아티스트 " + row.artistName());
		}
		if (row.sim() >= RecWeights.SIMILAR_REASON_MIN) {
			return new Reason("SIMILAR", "좋아한 곡들과 결이 비슷해요");
		}
		Map<String, Double> genres = profile.getOrDefault("genre", Map.of());
		return features.stream().filter(f -> f.dim().equals("genre"))
			.map(f -> Long.valueOf(f.key()))
			.filter(id -> genreNames.containsKey(id)
				&& (genres.getOrDefault(id.toString(), 0.0) > 0 || favoriteGenres.contains(id)))
			.max(Comparator.comparingDouble(id -> genres.getOrDefault(id.toString(), 0.0)))
			.map(id -> new Reason("GENRE", "즐겨 듣는 " + genreNames.get(id)))
			.orElse(new Reason("TASTE", "취향에 맞을 것 같아요"));
	}

	private Map<String, Map<String, Double>> loadProfile(Long userId) {
		return tasteProfileRepository.findProfileJson(userId)
			.map(json -> objectMapper.readValue(json, new TypeReference<Map<String, Map<String, Double>>>() {
			}))
			.map(map -> {
				Map<String, Map<String, Double>> safe = new HashMap<>();
				map.forEach((dim, weights) -> safe.put(dim, weights == null ? Map.of() : weights));
				return safe;
			})
			.orElse(Map.of());
	}

	private static Set<Long> positiveKeys(Map<String, Double> weights) {
		Set<Long> ids = new HashSet<>();
		if (weights != null) {
			weights.forEach((key, weight) -> {
				if (weight > 0) {
					ids.add(Long.valueOf(key));
				}
			});
		}
		return ids;
	}

	private static String truncate(String text) {
		return text.codePointCount(0, text.length()) <= REASON_MAX ? text
			: text.substring(0, text.offsetByCodePoints(0, REASON_MAX - 1)) + "…";
	}
}
