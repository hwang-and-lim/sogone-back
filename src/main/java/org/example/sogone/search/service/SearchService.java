package org.example.sogone.search.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogSearchResult;
import org.example.sogone.external.appleMusic.CatalogSearchType;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.global.common.PageResponse;
import org.example.sogone.music.InstrumentalTitles;
import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.repository.RatingQueryRepository;
import org.example.sogone.search.dto.SearchAllResponse;
import org.example.sogone.search.dto.SearchItems.AlbumItem;
import org.example.sogone.search.dto.SearchItems.ArtistItem;
import org.example.sogone.search.dto.SearchItems.TrackItem;
import org.example.sogone.search.dto.SearchItems.UserItem;
import org.example.sogone.search.dto.SearchPageResponse;
import org.example.sogone.search.dto.SearchType;
import org.example.sogone.search.repository.SearchQueryRepository;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 통합 검색·종류별 검색.
 * 곡·앨범·아티스트: DB를 먼저 찾고 Apple 검색 결과(1시간 캐시)를 뒤에 합친 뒤, 같은 Apple ID는 한 번만 남긴다.
 * 사용자: DB에서만. Apple을 못 부르면 DB 결과만 주고 partial = true.
 *
 * 종류별 검색의 페이지: Apple은 전체 개수를 주지 않으므로 DB 최대 50개 + Apple 최대 50개(25개씩 2번)를 합친
 * 목록(최대 100개)을 메모리에서 나눈다. 그래서 종류별 검색 결과는 최대 100개까지다
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchService {
	private static final int MIN_QUERY_LENGTH = 2;
	private static final int ALL_SIZE = 5;
	private static final int DB_LIMIT = 50;
	private static final int APPLE_PAGE_SIZE = 25;
	private static final int APPLE_MAX_PAGES = 2;

	private final SearchQueryRepository searchQueryRepository;
	private final RatingQueryRepository ratingQueryRepository;
	private final AppleMusicClient appleMusicClient;

	public SearchAllResponse searchAll(String rawQuery, Long viewerId) {
		String q = normalize(rawQuery);

		List<TrackItem> dbTracks = searchQueryRepository.searchTracks(q, ALL_SIZE, InstrumentalTitles.isWantedBy(q));
		List<AlbumItem> dbAlbums = searchQueryRepository.searchAlbums(q, ALL_SIZE);
		List<ArtistItem> dbArtists = searchQueryRepository.searchArtists(q, ALL_SIZE);
		List<UserItem> users = searchQueryRepository.searchUsers(q, viewerId, ALL_SIZE, 0);

		CatalogSearchResult apple;
		boolean partial = false;
		try {
			apple = appleMusicClient.search(q);   // 종류별 5개
		} catch (BusinessException e) {
			if (e.getErrorCode() != ErrorCode.EXTERNAL_API_UNAVAILABLE) {
				throw e;
			}
			log.warn("Apple 검색 실패 → DB 결과만 응답 (q={})", q);
			apple = CatalogSearchResult.empty();
			partial = true;
		}

		return new SearchAllResponse(
			withRatings(merge(dbTracks, toTrackItems(q, apple.tracks()), TrackItem::appleId, ALL_SIZE)),
			merge(dbAlbums, apple.albums().stream().map(this::toAlbumItem).toList(), AlbumItem::appleId, ALL_SIZE),
			merge(dbArtists, apple.artists().stream().map(this::toArtistItem).toList(), ArtistItem::appleId, ALL_SIZE),
			users,
			partial
		);
	}

	public SearchPageResponse<?> searchByType(String rawQuery, SearchType type, int page, int size, Long viewerId) {
		String q = normalize(rawQuery);
		if (page < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int safeSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);

		return switch (type) {
			case USER -> {
				long total = searchQueryRepository.countUsers(q, viewerId);
				List<UserItem> users = searchQueryRepository.searchUsers(q, viewerId, safeSize, (long)page * safeSize);
				yield SearchPageResponse.of(PageResponse.of(users, page, safeSize, total), false);
			}
			case TRACK -> {
				AppleResults<CatalogTrack> apple = appleResults(q, CatalogSearchType.SONGS, CatalogSearchResult::tracks);
				List<TrackItem> merged = merge(searchQueryRepository.searchTracks(q, DB_LIMIT, InstrumentalTitles.isWantedBy(q)),
					toTrackItems(q, apple.items()), TrackItem::appleId, Integer.MAX_VALUE);
				yield paginate(merged, page, safeSize, apple.partial(), this::withRatings);
			}
			case ALBUM -> {
				AppleResults<CatalogAlbum> apple = appleResults(q, CatalogSearchType.ALBUMS, CatalogSearchResult::albums);
				List<AlbumItem> merged = merge(searchQueryRepository.searchAlbums(q, DB_LIMIT),
					apple.items().stream().map(this::toAlbumItem).toList(), AlbumItem::appleId, Integer.MAX_VALUE);
				yield paginate(merged, page, safeSize, apple.partial(), Function.identity());
			}
			case ARTIST -> {
				AppleResults<CatalogArtist> apple = appleResults(q, CatalogSearchType.ARTISTS, CatalogSearchResult::artists);
				List<ArtistItem> merged = merge(searchQueryRepository.searchArtists(q, DB_LIMIT),
					apple.items().stream().map(this::toArtistItem).toList(), ArtistItem::appleId, Integer.MAX_VALUE);
				yield paginate(merged, page, safeSize, apple.partial(), Function.identity());
			}
			case ALL -> throw new IllegalArgumentException("ALL은 searchAll로 처리");
		};
	}

	/** 검색어 앞뒤 공백 제거 후 2자 이상인지 확인 */
	private String normalize(String rawQuery) {
		String q = rawQuery == null ? "" : rawQuery.strip();
		if (q.codePointCount(0, q.length()) < MIN_QUERY_LENGTH) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return q;
	}

	/** Apple 검색 결과를 25개씩 최대 2번 모은다. 장애면 지금까지 모은 것 + partial */
	private <T> AppleResults<T> appleResults(String q, CatalogSearchType type,
		Function<CatalogSearchResult, List<T>> extractor) {
		List<T> items = new ArrayList<>();
		try {
			for (int i = 0; i < APPLE_MAX_PAGES; i++) {
				List<T> pageItems = extractor.apply(
					appleMusicClient.searchByType(q, type, APPLE_PAGE_SIZE, i * APPLE_PAGE_SIZE));
				items.addAll(pageItems);
				if (pageItems.size() < APPLE_PAGE_SIZE) {
					break;   // 마지막 페이지
				}
			}
			return new AppleResults<>(items, false);
		} catch (BusinessException e) {
			if (e.getErrorCode() != ErrorCode.EXTERNAL_API_UNAVAILABLE) {
				throw e;
			}
			log.warn("Apple 검색 실패 → DB 결과만 응답 (q={}, type={})", q, type);
			return new AppleResults<>(items, true);
		}
	}

	/** DB 결과를 앞에, Apple 결과를 뒤에 두고 같은 Apple ID는 처음 나온 것만 남긴다 */
	private <T> List<T> merge(List<T> db, List<T> apple, Function<T, String> appleId, int limit) {
		Map<String, T> merged = new LinkedHashMap<>();
		for (T item : db) {
			merged.putIfAbsent(appleId.apply(item), item);
		}
		for (T item : apple) {
			merged.putIfAbsent(appleId.apply(item), item);
		}
		return merged.values().stream().limit(limit).toList();
	}

	private <T> SearchPageResponse<T> paginate(List<T> all, int page, int size, boolean partial,
		Function<List<T>, List<T>> enrich) {
		int from = (int)Math.min((long)page * size, all.size());
		int to = Math.min(from + size, all.size());
		List<T> content = enrich.apply(all.subList(from, to));
		return SearchPageResponse.of(PageResponse.of(content, page, size, all.size()), partial);
	}

	/**
	 * 곡에 DB 별점을 붙인다 (Apple ID로 한 번에). DB에 없는 곡은 rating null.
	 * Apple에서 찾은 곡이라도 DB에 저장돼 있으면 별점이 붙는다
	 */
	private List<TrackItem> withRatings(List<TrackItem> tracks) {
		Map<String, RatingSummary> ratings = ratingQueryRepository.findTrackRatingsByAppleIds(
			tracks.stream().map(TrackItem::appleId).toList());
		return tracks.stream().map(t -> t.withRating(ratings.get(t.appleId()))).toList();
	}

	/** 반주 버전은 검색어가 반주를 찾을 때만 남긴다 */
	private List<TrackItem> toTrackItems(String q, List<CatalogTrack> tracks) {
		boolean withInstrumental = InstrumentalTitles.isWantedBy(q);
		return tracks.stream()
			.filter(t -> withInstrumental || !InstrumentalTitles.isInstrumental(t.title()))
			.map(this::toTrackItem).toList();
	}

	private TrackItem toTrackItem(CatalogTrack t) {
		return new TrackItem(t.appleId(), t.title(), t.artistName(), t.albumName(), t.artworkUrl(),
			t.available() ? t.previewUrl() : null, null);
	}

	private AlbumItem toAlbumItem(CatalogAlbum a) {
		return new AlbumItem(a.appleId(), a.title(), a.artistName(), a.releaseDate(), a.artworkUrl());
	}

	private ArtistItem toArtistItem(CatalogArtist a) {
		return new ArtistItem(a.appleId(), a.name(), a.artworkUrl());
	}

	private record AppleResults<T>(List<T> items, boolean partial) {
	}
}
