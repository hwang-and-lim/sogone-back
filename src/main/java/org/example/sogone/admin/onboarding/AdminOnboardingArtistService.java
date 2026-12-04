package org.example.sogone.admin.onboarding;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.example.sogone.admin.audit.AuditAction;
import org.example.sogone.admin.audit.AuditLogger;
import org.example.sogone.admin.onboarding.OnboardingArtistDtos.ArtistEntry;
import org.example.sogone.admin.onboarding.OnboardingArtistDtos.ArtistRow;
import org.example.sogone.admin.onboarding.OnboardingArtistDtos.GenreRef;
import org.example.sogone.admin.onboarding.OnboardingArtistDtos.OnboardingArtists;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.music.service.CatalogEnsureService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/** 장르별 온보딩 아티스트 관리 (API 문서 16-9) */
@Service
@RequiredArgsConstructor
public class AdminOnboardingArtistService {
	static final int MAX_ACTIVE = 12;

	private final AdminOnboardingArtistRepository repository;
	private final CatalogEnsureService catalogEnsureService;
	private final AuditLogger auditLogger;
	private final TransactionTemplate transactionTemplate;

	public OnboardingArtists get(Long genreId) {
		GenreRef genre = repository.findGenre(genreId)
			.orElseThrow(() -> new BusinessException(ErrorCode.GENRE_NOT_FOUND));
		return new OnboardingArtists(genre, repository.findArtists(genreId));
	}

	/** DB에 없는 아티스트는 Apple에서 받아 저장한 뒤(트랜잭션 밖), 장르 목록을 통째로 바꾼다 */
	public OnboardingArtists update(Long adminId, Long genreId, List<ArtistEntry> entries) {
		if (entries.stream().filter(ArtistEntry::isActive).count() > MAX_ACTIVE) {
			throw new BusinessException(ErrorCode.TOO_MANY_ARTISTS);
		}
		if (new HashSet<>(entries.stream().map(ArtistEntry::appleId).toList()).size() != entries.size()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		repository.findGenre(genreId).orElseThrow(() -> new BusinessException(ErrorCode.GENRE_NOT_FOUND));
		List<Long> artistIds = entries.stream().map(e -> catalogEnsureService.ensureArtist(e.appleId())).toList();

		transactionTemplate.executeWithoutResult(status -> {
			repository.lockGenre(genreId);
			List<ArtistRow> before = repository.findArtists(genreId);
			repository.replace(genreId, artistIds, entries.stream().map(ArtistEntry::isActive).toList());
			auditLogger.record(adminId, AuditAction.ONBOARDING_ARTIST_UPDATE, "GENRE", genreId,
				AuditLogger.values("artists", before.stream().map(a -> entry(a.appleId(), a.isActive())).toList()),
				AuditLogger.values("artists", entries.stream().map(e -> entry(e.appleId(), e.isActive())).toList()),
				null);
		});
		return get(genreId);
	}

	private static Map<String, Object> entry(String appleId, boolean active) {
		return AuditLogger.values("appleId", appleId, "isActive", active);
	}
}
