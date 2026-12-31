package org.example.sogone.external.appleMusic;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import org.example.sogone.config.cache.CacheNames;
import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.dto.AppleAlbum;
import org.example.sogone.external.appleMusic.dto.AppleAlbumResponse;
import org.example.sogone.external.appleMusic.dto.AppleArtist;
import org.example.sogone.external.appleMusic.dto.AppleArtistResponse;
import org.example.sogone.external.appleMusic.dto.AppleArtwork;
import org.example.sogone.external.appleMusic.dto.AppleRelationship;
import org.example.sogone.external.appleMusic.dto.AppleSearchResponse;
import org.example.sogone.external.appleMusic.dto.AppleTrack;
import org.example.sogone.external.appleMusic.dto.AppleTrackResponse;
import org.example.sogone.external.appleMusic.resilience.AppleMusicGuard;
import org.example.sogone.external.appleMusic.stats.AppleApiPurpose;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.util.UriComponentsBuilder;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Apple Music API를 실제로 호출
 *  1) 스토어프런트·언어 같은 공통 파라미터를 채워서 AppleMusicApi 호출
 *  2) Apple 에러를 로컬 방식으로 변환 (404 → 빈 결과, 401 → 토큰 재생성 후 1회 재시도, 429·5xx·타임아웃 → 503)
 *     429·5xx 재시도, 서킷 브레이커, 호출 통계는 AppleMusicGuard가 담당
 *  3) Apple DTO를 로컬 모델(CatalogTrack)로 변환해서, Apple 응답 구조가 이 패키지 밖으로 나가지 않게 함
 *  4) 조회 결과(로컬 모델)를 Redis에 캐시 (CacheNames의 TTL). 404(빈 결과)는 캐시하지 않음
 *     검색어 키는 앞뒤 공백 제거 + 소문자로 정규화해 " 아이유"와 "아이유"가 같은 캐시를 쓰게 한다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppleMusicClient {
	private static final String SONG_INCLUDE = "albums,artists";
	private static final String ALBUM_INCLUDE = "artists,tracks";
	// 아티스트 상세: 인기곡·정규 앨범·비슷한 아티스트 (Apple이 정리해 둔 뷰)
	private static final String ARTIST_VIEWS = "top-songs,full-albums,similar-artists";
	private static final String SEARCH_TYPE_SONGS = "songs";
	private static final String SEARCH_TYPE_ALL = "songs,albums,artists";
	private static final int UNIFIED_SEARCH_LIMIT = 5;
	private static final int MAX_SEARCH_LIMIT = 25;
	private static final String GENERIC_GENRE = "Music";

	private final AppleMusicApi api;
	private final AppleMusicTokenProvider tokenProvider;
	private final AppleMusicProperties properties;
	private final AppleMusicGuard guard;

	// Optional은 Spring Cache가 풀어서 저장한다. #result는 안의 값 → empty(404)면 null이라 캐시하지 않음
	@Cacheable(cacheNames = CacheNames.APPLE_TRACK, key = "#appleId", unless = "#result == null")
	public Optional<CatalogTrack> getTrack(String appleId) {
		AppleTrackResponse response = call(AppleApiPurpose.TRACK, () ->
			api.track(properties.storefront(), appleId, SONG_INCLUDE, properties.language()));

		return Optional.ofNullable(response)
			.map(AppleTrackResponse::first)
			.map(this::toTrack);
	}

	/** 곡 여러 개를 한 번에 조회 (앨범·아티스트 포함). Apple에 없는 곡은 결과에서 빠진다. 저장용이라 캐시하지 않는다 */
	public List<CatalogTrack> getTracks(List<String> appleIds) {
		if (appleIds.isEmpty()) {
			return List.of();
		}
		AppleTrackResponse response = call(AppleApiPurpose.TRACK, () ->
			api.tracks(properties.storefront(), String.join(",", appleIds), SONG_INCLUDE, properties.language()));

		return response == null ? List.of() : nullToEmpty(response.data()).stream().map(this::toTrack).toList();
	}

	@Cacheable(cacheNames = CacheNames.APPLE_ALBUM, key = "#appleId", unless = "#result == null")
	public Optional<CatalogAlbumDetail> getAlbum(String appleId) {
		AppleAlbumResponse response = call(AppleApiPurpose.ALBUM, () ->
			api.album(properties.storefront(), appleId, ALBUM_INCLUDE, properties.language()));

		return Optional.ofNullable(response)
			.map(AppleAlbumResponse::first)
			.map(this::toAlbumDetail);
	}

	@Cacheable(cacheNames = CacheNames.APPLE_ARTIST, key = "#appleId", unless = "#result == null")
	public Optional<CatalogArtistDetail> getArtist(String appleId) {
		AppleArtistResponse response = call(AppleApiPurpose.ARTIST, () ->
			api.artist(properties.storefront(), appleId, ARTIST_VIEWS, properties.language()));

		return Optional.ofNullable(response)
			.map(AppleArtistResponse::first)
			.map(this::toArtistDetail);
	}

	/**
	 * 디스코그래피 다음 페이지 (정규 앨범). 첫 페이지는 getArtist의 albums에 들어 있다.
	 * 없는 아티스트(404)면 빈 페이지
	 */
	@Cacheable(cacheNames = CacheNames.APPLE_ARTIST_ALBUMS, key = "#appleId + ':' + #offset")
	public CatalogAlbumPage getArtistAlbums(String appleId, int offset) {
		AppleRelationship<AppleAlbum> response = call(AppleApiPurpose.ARTIST, () ->
			api.artistFullAlbums(properties.storefront(), appleId, offset, properties.language()));

		if (response == null) {
			return CatalogAlbumPage.empty();
		}
		return new CatalogAlbumPage(mapAll(response, this::toAlbum), nextOffset(response.next()));
	}

	/**
	 * 종류 하나만 검색 (검색 결과 "더보기"용). 결과는 그 종류 목록만 채워진 CatalogSearchResult.
	 * @param type CatalogSearchType의 Apple 이름 (songs·albums·artists)
	 */
	@Cacheable(cacheNames = CacheNames.APPLE_SEARCH_TYPE,
		key = "#term.strip().toLowerCase() + ':' + #type + ':' + #limit + ':' + (#offset ?: 0)")
	public CatalogSearchResult searchByType(String term, CatalogSearchType type, int limit, Integer offset) {
		int safeLimit = Math.min(Math.max(limit, 1), MAX_SEARCH_LIMIT);

		AppleSearchResponse response = call(AppleApiPurpose.SEARCH, () ->
			api.search(properties.storefront(), term, type.appleName(), safeLimit, offset, properties.language()));

		if (response == null || response.results() == null) {
			return CatalogSearchResult.empty();
		}
		AppleSearchResponse.Results results = response.results();
		return new CatalogSearchResult(
			type == CatalogSearchType.ARTISTS ? mapAll(results.artists(), this::toArtist) : List.of(),
			type == CatalogSearchType.SONGS ? mapAll(results.tracks(), this::toTrack) : List.of(),
			type == CatalogSearchType.ALBUMS ? mapAll(results.albums(), this::toAlbum) : List.of()
		);
	}

	// 키: 정규화한 검색어 + limit + offset (types는 songs로 고정이라 캐시 이름으로 구분)
	@Cacheable(cacheNames = CacheNames.APPLE_SEARCH_TRACKS,
		key = "#term.strip().toLowerCase() + ':' + #limit + ':' + (#offset ?: 0)")
	public List<CatalogTrack> searchTracks(String term, int limit, Integer offset) {
		int safeLimit = Math.min(Math.max(limit, 1), MAX_SEARCH_LIMIT);

		AppleSearchResponse response = call(AppleApiPurpose.SEARCH, () ->
			api.search(properties.storefront(), term, SEARCH_TYPE_SONGS, safeLimit, offset, properties.language()));

		return mapAll(response == null ? null : response.tracksOrNull(), this::toTrack);
	}

	// 키: 정규화한 검색어 (types·limit은 고정값이라 캐시 이름으로 구분)
	@Cacheable(cacheNames = CacheNames.APPLE_SEARCH, key = "#term.strip().toLowerCase()")
	public CatalogSearchResult search(String term) {
		AppleSearchResponse response = call(AppleApiPurpose.SEARCH, () -> api.search(
			properties.storefront(), term, SEARCH_TYPE_ALL, UNIFIED_SEARCH_LIMIT, null, properties.language()));

		AppleSearchResponse.Results results = (response == null)
			? null : response.results();

		if (results == null) {
			return CatalogSearchResult.empty();
		}

		return new CatalogSearchResult(
			mapAll(results.artists(), this::toArtist),
			mapAll(results.tracks(), this::toTrack),
			mapAll(results.albums(), this::toAlbum)
		);
	}

	/**
	 * Apple 호출 공통 경로.
	 * 재시도·서킷 브레이커·통계·예외 변환은 AppleMusicGuard가 담당하고, 여기서는 401(토큰 만료)만 처리한다:
	 * 토큰을 다시 만들어 한 번 더 호출하고, 그래도 401이면 503
	 */
	private <T> T call(AppleApiPurpose purpose, Supplier<T> request) {
		try {
			return guard.execute(purpose, request);
		} catch (HttpClientErrorException.Unauthorized e) {
			log.warn("Apple Music 401 응답, 토큰 재발급하여 재시도");
			tokenProvider.invalidate();
			try {
				return guard.execute(purpose, request);
			} catch (HttpClientErrorException.Unauthorized retryFail) {
				log.error("Apple Music 재발급 인증 실패");
				throw new BusinessException(ErrorCode.EXTERNAL_API_UNAVAILABLE);
			}
		}
	}

	private CatalogTrack toTrack(AppleTrack track) {
		AppleTrack.Attributes a = track.attributes();
		AppleTrack.Relationships rel = track.relationships();

		CatalogAlbum album = (rel == null || rel.albums() == null) ? null :
			Optional.ofNullable(rel.albums().first()).map(this::toAlbum).orElse(null);

		List<CatalogArtist> artists = (rel == null || rel.artists() == null) ? List.of() :
			nullToEmpty(rel.artists().data()).stream().map(this::toArtist).toList();

		AppleArtwork artwork = a.artwork();

		return new CatalogTrack(
			track.id(),
			a.isrc(),
			a.name(),
			a.artistName(),
			a.albumName(),
			a.durationInMillis(),
			parseReleaseDate(a.releaseDate()),
			a.composerName(),
			a.contentRating(),
			a.discNumber(),
			a.trackNumber(),
			filterGenres(a.genreNames()),
			a.url(),
			a.previewUrl(),
			artwork == null ? null : artwork.url(),
			artwork == null ? null : artwork.bgColor(),
			a.playParams() != null,
			album,
			artists
		);

	}

	private CatalogAlbum toAlbum(AppleAlbum album) {
		AppleAlbum.Attributes a = album.attributes();
		AppleArtwork artwork = a.artwork();

		return new CatalogAlbum(
			album.id(),
			a.name(),
			a.artistName(),
			parseReleaseDate(a.releaseDate()),
			a.recordLabel(),
			a.copyright(),
			a.upc(),
			a.trackCount(),
			Boolean.TRUE.equals(a.isSingle()),
			filterGenres(a.genreNames()),
			a.url(),
			artwork == null ? null : artwork.url(),
			artwork == null ? null : artwork.bgColor()
		);
	}

	private CatalogAlbumDetail toAlbumDetail(AppleAlbum album) {
		AppleAlbum.Relationships rel = album.relationships();

		List<CatalogArtist> artists =
			(rel == null || rel.artists() == null) ? List.of() : mapAll(rel.artists(), this::toArtist);
		List<CatalogTrack> tracks = (rel == null || rel.tracks() == null) ? List.of()
			: nullToEmpty(rel.tracks().data()).stream()
			  .filter(t -> SEARCH_TYPE_SONGS.equals(t.type()))   // 뮤직비디오 제외
			  .map(this::toTrack)
			  .toList();

		return new CatalogAlbumDetail(toAlbum(album), artists, tracks);
	}

	private CatalogArtist toArtist(AppleArtist artist) {
		AppleArtist.Attributes a = artist.attributes();
		return new CatalogArtist(
			artist.id(),
			a == null ? null : a.name(),
			a == null ? null : (a.artwork() == null) ? null : a.artwork().url(),
			a == null ? null : a.url()
		);
	}

	private CatalogArtistDetail toArtistDetail(AppleArtist artist) {
		AppleArtist.Views views = artist.views();

		// 아티스트 대표 장르를 정하는 데 쓰는 장르 이름 (attributes가 없으면 빈 목록)
		List<String> genreNames = (artist.attributes() == null) ? List.of()
			: filterGenres(artist.attributes().genreNames());

		if (views == null) {
			return new CatalogArtistDetail(toArtist(artist), genreNames, List.of(), List.of(), List.of(), null);
		}

		List<CatalogTrack> topTracks = (views.topSongs() == null) ? List.of()
			: nullToEmpty(views.topSongs().data()).stream()
				.filter(t -> SEARCH_TYPE_SONGS.equals(t.type()))   // 뮤직비디오 제외
				.map(this::toTrack)
				.toList();

		return new CatalogArtistDetail(
			toArtist(artist),
			genreNames,
			mapAll(views.fullAlbums(), this::toAlbum),
			topTracks,
			mapAll(views.similarArtists(), this::toArtist),
			views.fullAlbums() == null ? null : nextOffset(views.fullAlbums().next()));
	}

	/** Apple next 링크(예: /v1/catalog/kr/artists/1/view/full-albums?offset=25)에서 offset만 꺼낸다. 없으면 null */
	private Integer nextOffset(String next) {
		if (next == null || next.isBlank()) {
			return null;
		}
		String offset = UriComponentsBuilder.fromUriString(next).build().getQueryParams().getFirst("offset");
		try {
			return offset == null ? null : Integer.valueOf(offset);
		} catch (NumberFormatException e) {
			log.warn("Apple next 링크의 offset을 읽을 수 없음 : {}", next);
			return null;
		}
	}

	private LocalDate parseReleaseDate(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			return switch (value.length()) {
				case 4 -> LocalDate.of(Integer.parseInt(value), 1, 1);
				case 7 -> LocalDate.parse(value + "-01");
				default -> LocalDate.parse(value);
			};
		} catch (DateTimeParseException | NumberFormatException e) {
			log.warn("Apple 발매일 형식을 해석할 수 없습니다: {}", value);
			return null;
		}
	}

	private List<String> filterGenres(List<String> genres) {
		return nullToEmpty(genres).stream()
			.filter(g -> !GENERIC_GENRE.equals(g))
			.toList();
	}

	private <T> List<T> nullToEmpty(List<T> list) {
		return list == null ? List.of() : list;
	}

	private <T, R> List<R> mapAll(AppleRelationship<T> relationship, Function<T, R> mapper) {
		if (relationship == null) {
			return List.of();
		}

		return nullToEmpty(relationship.data()).stream()
			.map(mapper)
			.toList();
	}
}
