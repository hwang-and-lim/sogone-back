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
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Apple Music API를 실제로 호출
 *  1) 스토어프런트·언어 같은 공통 파라미터를 채워서 AppleMusicApi 호출
 *  2) Apple 에러를 로컬 방식으로 변환 (404 → 빈 결과, 401 → 토큰 재생성 후 1회 재시도, 429·5xx·타임아웃 → 503)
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
	private static final String ARTIST_INCLUDE = "albums";   // 아티스트에는 tracks 관계가 없다
	private static final String SEARCH_TYPE_SONGS = "songs";
	private static final String SEARCH_TYPE_ALL = "songs,albums,artists";
	private static final int UNIFIED_SEARCH_LIMIT = 5;
	private static final int MAX_SEARCH_LIMIT = 25;
	private static final String GENERIC_GENRE = "Music";

	private final AppleMusicApi api;
	private final AppleMusicTokenProvider tokenProvider;
	private final AppleMusicProperties properties;

	// Optional은 Spring Cache가 풀어서 저장한다. #result는 안의 값 → empty(404)면 null이라 캐시하지 않음
	@Cacheable(cacheNames = CacheNames.APPLE_TRACK, key = "#appleId", unless = "#result == null")
	public Optional<CatalogTrack> getTrack(String appleId) {
		AppleTrackResponse response = call(() ->
			api.track(properties.storefront(), appleId, SONG_INCLUDE, properties.language()));

		return Optional.ofNullable(response)
			.map(AppleTrackResponse::first)
			.map(this::toTrack);
	}

	@Cacheable(cacheNames = CacheNames.APPLE_ALBUM, key = "#appleId", unless = "#result == null")
	public Optional<CatalogAlbumDetail> getAlbum(String appleId) {
		AppleAlbumResponse response = call(() ->
			api.album(properties.storefront(), appleId, ALBUM_INCLUDE, properties.language()));

		return Optional.ofNullable(response)
			.map(AppleAlbumResponse::first)
			.map(this::toAlbumDetail);
	}

	@Cacheable(cacheNames = CacheNames.APPLE_ARTIST, key = "#appleId", unless = "#result == null")
	public Optional<CatalogArtistDetail> getArtist(String appleId) {
		AppleArtistResponse response = call(() ->
			api.artist(properties.storefront(), appleId, ARTIST_INCLUDE, properties.language()));

		return Optional.ofNullable(response)
			.map(AppleArtistResponse::first)
			.map(this::toArtistDetail);
	}

	// 키: 정규화한 검색어 + limit + offset (types는 songs로 고정이라 캐시 이름으로 구분)
	@Cacheable(cacheNames = CacheNames.APPLE_SEARCH_TRACKS,
		key = "#term.strip().toLowerCase() + ':' + #limit + ':' + (#offset ?: 0)")
	public List<CatalogTrack> searchTracks(String term, int limit, Integer offset) {
		int safeLimit = Math.min(Math.max(limit, 1), MAX_SEARCH_LIMIT);

		AppleSearchResponse response = call(() ->
			api.search(properties.storefront(), term, SEARCH_TYPE_SONGS, safeLimit, offset, properties.language()));

		return mapAll(response == null ? null : response.tracksOrNull(), this::toTrack);
	}

	// 키: 정규화한 검색어 (types·limit은 고정값이라 캐시 이름으로 구분)
	@Cacheable(cacheNames = CacheNames.APPLE_SEARCH, key = "#term.strip().toLowerCase()")
	public CatalogSearchResult search(String term) {
		AppleSearchResponse response = call(() -> api.search(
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

	private <T> T call(Supplier<T> request) {
		try {
			return execute(request);
		} catch (HttpClientErrorException.Unauthorized e) {
			log.warn("Apple Music 401 응답, 토큰 재발급하여 재시도");
			tokenProvider.invalidate();
			try {
				return execute(request);
			} catch (HttpClientErrorException.Unauthorized retryFail) {
				log.error("Apple Music 재발급 인증 실패");
				throw new BusinessException(ErrorCode.EXTERNAL_API_UNAVAILABLE);
			}
		}
	}

	private <T> T execute(Supplier<T> request) {
		try {
			return request.get();
		} catch (HttpClientErrorException.Unauthorized e) {
			throw e;
		} catch (HttpClientErrorException.NotFound e) {
			return null;
		} catch (HttpClientErrorException e) {
			if (e.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS) {
				log.warn("Apple Music 429 응답");
				throw new AppleMusicRateLimitException();
			}

			log.error("Apple Music 요청 오류 {} : {}", e.getStatusCode(), e.getResponseBodyAsString());
			throw new BusinessException(ErrorCode.EXTERNAL_API_UNAVAILABLE);
		} catch (RestClientException e) {
			log.error("Apple Music 호출 실패 : {}", e.getMessage());
			throw new BusinessException(ErrorCode.EXTERNAL_API_UNAVAILABLE);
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
		AppleArtist.Relationships rel = artist.relationships();

		List<CatalogAlbum> albums = (rel == null) ? List.of() : mapAll(rel.albums(), this::toAlbum);
		// 아티스트 대표 장르를 정하는 데 쓰는 장르 이름 (attributes가 없으면 빈 목록)
		List<String> genreNames = (artist.attributes() == null) ? List.of()
			: filterGenres(artist.attributes().genreNames());

		return new CatalogArtistDetail(toArtist(artist), genreNames, albums);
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
