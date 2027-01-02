package org.example.sogone.recommendation.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.recommendation.KoreanJosa;
import org.example.sogone.recommendation.RecWeights;
import org.example.sogone.recommendation.dto.FeedbackRequest;
import org.example.sogone.recommendation.dto.HomeResponse;
import org.example.sogone.recommendation.dto.HomeSection;
import org.example.sogone.recommendation.dto.ImpressionAction;
import org.example.sogone.recommendation.dto.RecItem;
import org.example.sogone.recommendation.dto.RecSection;
import org.example.sogone.recommendation.repository.CandidateRepository;
import org.example.sogone.recommendation.repository.CandidateRepository.Picked;
import org.example.sogone.recommendation.repository.RecommendationRepository;
import org.example.sogone.recommendation.repository.RecommendationRepository.DailyPick;
import org.example.sogone.recommendation.repository.RecommendationRepository.HomeUser;
import org.example.sogone.recommendation.repository.RecommendationRepository.TrackInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/**
 * 홈 화면·섹션 새로고침·피드백·반응 기록.
 * 보여 준 곡마다 노출 행을 만들어 impressionId로 준다
 */
@Service
@RequiredArgsConstructor
public class RecommendationService {
	private final CandidateRepository candidateRepository;
	private final RecommendationRepository recommendationRepository;
	private final CommunityPicks communityPicks;
	private final CatalogEnsureService catalogEnsureService;
	private final TransactionTemplate transactionTemplate;

	@Transactional
	public HomeResponse home(Long userId) {
		HomeUser user = onboardedUser(userId);
		HomeResponse.Today today = today(userId);
		HomeSection community = communityPicks.section(userId, false);
		HomeResponse.Greeting greeting = new HomeResponse.Greeting(user.nickname(), user.ratingCount());
		if (recommendationRepository.isPreparing(userId)) {
			return new HomeResponse(greeting, today, List.of(), community, true);
		}
		List<HomeSection> sections = new ArrayList<>();
		Set<Long> shown = new HashSet<>();
		for (RecSection section : RecSection.TRACK_SECTIONS) {
			trackSection(userId, user, section, RecWeights.SECTION_SIZE, shown)
				.filter(s -> !s.items().isEmpty())
				.ifPresent(sections::add);
		}
		return new HomeResponse(greeting, today, sections, community, null);
	}

	/** 섹션 하나 새로고침 (홈 섹션과 같은 모양) */
	@Transactional
	public HomeSection section(Long userId, RecSection section, int size) {
		if (size < 1 || section == RecSection.TODAY) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		HomeUser user = onboardedUser(userId);
		if (section == RecSection.COMMUNITY) {
			return communityPicks.section(userId, true);
		}
		return trackSection(userId, user, section, Math.min(size, RecWeights.MAX_SECTION_SIZE), new HashSet<>())
			.orElseGet(() -> HomeSection.tracks(section, null, List.of()));
	}

	/** 관심 없어요·이미 알아요: 곡당 하나 (다시 보내면 type만 바뀜) */
	public void feedback(Long userId, String appleId, FeedbackRequest request) {
		Long trackId = catalogEnsureService.ensureTrack(appleId);
		transactionTemplate.executeWithoutResult(status -> {
			recommendationRepository.upsertFeedback(userId, trackId, request.type().name());
			if (request.impressionId() != null) {
				recommendationRepository.setAction(userId, request.impressionId(), ImpressionAction.DISMISS.name());
			}
		});
	}

	@Transactional
	public void deleteFeedback(Long userId, String appleId) {
		recommendationRepository.deleteFeedback(userId, appleId);
	}

	/** 마지막 반응 하나만 남긴다. 내 노출이 아니면 404 */
	@Transactional
	public void action(Long userId, Long impressionId, ImpressionAction action) {
		if (!recommendationRepository.setAction(userId, impressionId, action.name())) {
			throw new BusinessException(ErrorCode.IMPRESSION_NOT_FOUND);
		}
	}

	/* ---------- 오늘의 추천 ---------- */

	/**
	 * 오늘 날짜 추천이 없으면(자정 배치 전에 가입 등) 지금 만든다.
	 * 있으면 하루 동안 그대로 두되, 그사이 평가·리뷰했거나 인생곡에 넣은 곡과 반주 버전만 다른 후보로 바꾼다
	 */
	public void ensureDailyPicks(Long userId, LocalDate date) {
		int removed = recommendationRepository.deleteKnownDailyPicks(userId, date);
		Set<Integer> filled = recommendationRepository.findDailyPicks(userId, date).stream()
			.map(DailyPick::position).collect(Collectors.toSet());
		if (removed == 0 && !filled.isEmpty()) {
			return;
		}
		Iterator<Picked> candidates = candidateRepository.topForDaily(userId, RecWeights.DAILY_SIZE).iterator();
		for (int position = 1; position <= RecWeights.DAILY_SIZE && candidates.hasNext(); position++) {
			if (!filled.contains(position)) {
				Picked picked = candidates.next();
				recommendationRepository.insertDailyPick(userId, date,
					new DailyPick(position, picked.trackId(), picked.reasonText()));
			}
		}
	}

	private HomeResponse.Today today(Long userId) {
		LocalDate date = LocalDate.now(CandidateService.ZONE);
		ensureDailyPicks(userId, date);
		List<DailyPick> picks = recommendationRepository.findDailyPicks(userId, date);
		Map<Long, TrackInfo> infos = recommendationRepository.findTrackInfos(userId,
			picks.stream().map(DailyPick::trackId).toList());
		List<RecItem> items = new ArrayList<>();
		for (DailyPick pick : picks) {
			TrackInfo info = infos.get(pick.trackId());
			Long impressionId = recommendationRepository.insertImpression(userId, pick.trackId(),
				RecSection.TODAY.name(), pick.position(), null, RecWeights.ALGORITHM);
			items.add(new RecItem(impressionId, info.track(), info.rating(), pick.reasonText(), info.myScore(),
				info.inWishlist()));
		}
		return new HomeResponse.Today(date, items);
	}

	/* ---------- 곡 섹션 ---------- */

	private Optional<HomeSection> trackSection(Long userId, HomeUser user, RecSection section, int size,
		Set<Long> alreadyShown) {
		List<Picked> picked = candidateRepository.pick(userId, section, size, alreadyShown);
		if (picked.isEmpty()) {
			return Optional.empty();
		}
		Map<Long, TrackInfo> infos = recommendationRepository.findTrackInfos(userId,
			picked.stream().map(Picked::trackId).toList());
		List<RecItem> items = new ArrayList<>();
		for (int i = 0; i < picked.size(); i++) {
			Picked p = picked.get(i);
			TrackInfo info = infos.get(p.trackId());
			Long impressionId = recommendationRepository.insertImpression(userId, p.trackId(), section.name(), i + 1,
				p.batchId(), p.algorithm());
			items.add(new RecItem(impressionId, info.track(), info.rating(), p.reasonText(), info.myScore(),
				info.inWishlist()));
			alreadyShown.add(p.trackId());
		}

		Picked first = picked.getFirst();
		return Optional.of(switch (section) {
			case SIMILAR_TO -> similarToSection(userId, first.reasonTrackId(), items);
			case GENRE -> recommendationRepository.findGenre(first.reasonGenreId())
				.map(g -> new HomeSection(section, "최근 즐겨 평가한 장르: " + g.name(), null,
					new HomeSection.GenreRef(g.id(), g.slug()), items, null))
				.orElseGet(() -> HomeSection.tracks(section, "최근 즐겨 평가한 장르", items));
			default -> HomeSection.tracks(section, user.nickname() + "님이 좋아할 곡", items);
		});
	}

	private HomeSection similarToSection(Long userId, Long baseTrackId, List<RecItem> items) {
		HomeSection.BaseTrack base = recommendationRepository.findBaseTrack(baseTrackId).orElse(null);
		String stars = recommendationRepository.findMyScore(userId, baseTrackId).map(RecommendationService::stars)
			.orElse("");
		String title = base == null ? "좋아한 곡과 비슷한 곡"
			: (stars.isEmpty() ? "" : "★" + stars + "를 준 ") + "「" + base.title() + "」"
				+ KoreanJosa.pick(base.title(), "과", "와") + " 비슷한 곡";
		return new HomeSection(RecSection.SIMILAR_TO, title, base, null, items, null);
	}

	/** 1~10 → "5", "4.5" */
	static String stars(int score) {
		return score % 2 == 0 ? String.valueOf(score / 2) : (score / 2) + ".5";
	}

	private HomeUser onboardedUser(Long userId) {
		HomeUser user = recommendationRepository.findUser(userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		if (!user.onboarded()) {
			throw new BusinessException(ErrorCode.NOT_ONBOARDED);
		}
		return user;
	}
}
