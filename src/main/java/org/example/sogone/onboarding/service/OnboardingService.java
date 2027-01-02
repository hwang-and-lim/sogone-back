package org.example.sogone.onboarding.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.InstrumentalTitles;
import org.example.sogone.music.dto.GenreSummary;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.music.repository.ArtistFollowRepository;
import org.example.sogone.music.service.CatalogEnsureService;
import org.example.sogone.onboarding.dto.OnboardingArtistGroup;
import org.example.sogone.onboarding.dto.OnboardingCompleteRequest;
import org.example.sogone.onboarding.dto.OnboardingTracksResponse;
import org.example.sogone.onboarding.repository.OnboardingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import org.example.sogone.outbox.OutboxEventTypes;
import org.example.sogone.outbox.ArtistTracksEvents;
import org.example.sogone.outbox.OutboxRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 온보딩: 장르 → 아티스트 → 좋아하는 곡을 고르고 마지막에 한 번에 저장 (API 문서 3장) */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnboardingService {
	static final String FOLLOW_SOURCE = "ONBOARDING";
	private static final int MAX_TRACKS = 30;
	private static final int MIN_GENRES = 3;
	private static final Pattern NICKNAME = Pattern.compile("^[가-힣A-Za-z0-9_]{2,20}$");

	private final OnboardingRepository onboardingRepository;
	private final OutboxRepository outboxRepository;
	private final ArtistTracksEvents artistTracksEvents;
	private final ArtistFollowRepository artistFollowRepository;
	private final AppleMusicClient appleMusicClient;
	private final CatalogEnsureService catalogEnsureService;
	private final TransactionTemplate transactionTemplate;

	/** 고른 장르마다 활성 온보딩 아티스트 (요청한 장르 순서, 장르당 최대 12명) */
	public List<OnboardingArtistGroup> getArtists(List<Long> genreIds) {
		return onboardingRepository.findActiveGenres(genreIds).stream()
			.map(genre -> new OnboardingArtistGroup(genre, onboardingRepository.findActiveArtists(genre.id())))
			.toList();
	}

	/**
	 * 고른 아티스트의 인기곡을 한 곡씩 번갈아 섞어 최대 30곡 (아티스트 상세 캐시 재사용, 반주 버전 제외).
	 * Apple에 없는 아티스트는 건너뛰고, 장애로 못 받은 아티스트가 있으면 partial
	 */
	public OnboardingTracksResponse getTracks(List<String> artistAppleIds) {
		List<List<CatalogTrack>> perArtist = new ArrayList<>();
		boolean partial = false;
		for (String appleId : artistAppleIds.stream().distinct().toList()) {
			try {
				appleMusicClient.getArtist(appleId).map(CatalogArtistDetail::topTracks)
					.map(tracks -> tracks.stream().filter(t -> !InstrumentalTitles.isInstrumental(t.title())).toList())
					.ifPresent(perArtist::add);
			} catch (BusinessException e) {
				if (e.getErrorCode() != ErrorCode.EXTERNAL_API_UNAVAILABLE) {
					throw e;
				}
				partial = true;
			}
		}

		Map<String, TrackCard.Track> mixed = new LinkedHashMap<>();
		for (int round = 0; mixed.size() < MAX_TRACKS; round++) {
			boolean added = false;
			for (List<CatalogTrack> tracks : perArtist) {
				if (round < tracks.size() && mixed.size() < MAX_TRACKS) {
					CatalogTrack t = tracks.get(round);
					mixed.putIfAbsent(t.appleId(), new TrackCard.Track(t.appleId(), t.title(), t.artistName(),
						t.albumName(), t.artworkUrl(), t.available() ? t.previewUrl() : null));
					added = true;
				}
			}
			if (!added) {
				break;
			}
		}
		return new OnboardingTracksResponse(List.copyOf(mixed.values()), partial);
	}

	/**
	 * 온보딩 완료. DB에 없는 곡·아티스트는 Apple에서 받아 먼저 저장(트랜잭션 밖)한 뒤 한 트랜잭션으로 저장한다.
	 * 끝나면 추천 후보 계산을 요청한다 (outbox OnboardingCompleted)
	 */
	public void complete(Long userId, OnboardingCompleteRequest request) {
		List<Long> genreIds = request.genreIds().stream().distinct().toList();
		if (onboardingRepository.findActiveGenres(genreIds).size() < MIN_GENRES) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);   // 없는·비활성 장르를 빼면 3개 미만
		}
		String nickname = request.nickname() == null ? null : request.nickname().strip();
		if (nickname != null && !NICKNAME.matcher(nickname).matches()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		var favorites = request.favoriteTracks().stream()
			.collect(java.util.stream.Collectors.toMap(f -> f.appleId(), f -> f, (a, b) -> a, LinkedHashMap::new));
		if (favorites.size() < 3) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);   // 같은 곡을 여러 번 보낸 경우
		}

		// Apple 호출(필요하면 저장)은 트랜잭션 밖에서
		List<Long> artistIds = request.artistAppleIds().stream().distinct().map(catalogEnsureService::ensureArtist).toList();
		List<Long> trackIds = favorites.keySet().stream().map(catalogEnsureService::ensureTrack).toList();
		List<String> sources = favorites.values().stream().map(f -> f.source().name()).toList();

		transactionTemplate.executeWithoutResult(status -> {
			if (onboardingRepository.lockAndCheckOnboarded(userId)) {
				throw new BusinessException(ErrorCode.ALREADY_ONBOARDED);
			}
			if (nickname != null) {
				if (onboardingRepository.isNicknameTakenByOther(userId, nickname)) {
					throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME);
				}
				onboardingRepository.updateNickname(userId, nickname);
			}
			onboardingRepository.saveFavoriteGenres(userId, genreIds);
			for (Long artistId : artistIds) {
				if (artistFollowRepository.follow(userId, artistId, FOLLOW_SOURCE)) {
					artistFollowRepository.incrementFollowerCount(artistId);
				}
			}
			onboardingRepository.saveFavoriteTracks(userId, trackIds, sources);
			onboardingRepository.markOnboarded(userId);
			outboxRepository.append("USER", userId, OutboxEventTypes.ONBOARDING_COMPLETED,
				"{\"userId\":%d}".formatted(userId));   // 추천 후보 계산 요청
			// 고른 아티스트의 인기곡을 저장하며 추천을 늘려 간다 (먼저 있는 곡으로 홈을 보여 준다)
			request.artistAppleIds().stream().distinct().forEach(id -> artistTracksEvents.requestForUser(id, userId));
		});
	}

	/** 장르 정보 (테스트·운영 도구에서 쓰는 보조 메서드) */
	public List<GenreSummary> genres(List<Long> genreIds) {
		return onboardingRepository.findActiveGenres(genreIds);
	}
}
