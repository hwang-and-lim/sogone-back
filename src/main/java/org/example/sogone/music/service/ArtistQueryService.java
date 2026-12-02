package org.example.sogone.music.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.example.sogone.music.dto.AlbumsCursor;
import org.example.sogone.music.dto.ArtistAlbumItem;
import org.example.sogone.music.dto.ArtistCard;
import org.example.sogone.music.dto.ArtistResponse;
import org.example.sogone.music.dto.GenreSummary;
import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.dto.TrackCard;
import org.example.sogone.music.entity.Album;
import org.example.sogone.music.entity.Artist;
import org.example.sogone.music.entity.Track;
import org.example.sogone.music.entity.TrackArtist;
import org.example.sogone.music.repository.AlbumArtistRepository;
import org.example.sogone.music.repository.ArtistRepository;
import org.example.sogone.music.repository.RatingQueryRepository;
import org.example.sogone.music.repository.SimilarArtistRepository;
import org.example.sogone.music.repository.TrackArtistRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * 아티스트 상세 응답 조립 (읽기 전용).
 * - 아티스트 정보·통계·팔로우 여부는 DB
 * - 인기곡·앨범·비슷한 아티스트는 Apple 뷰(detail)에 DB 별점을 Apple ID로 한 번에 붙인다
 * - detail이 없으면(Apple 장애) DB에 저장된 앨범·곡·비슷한 아티스트로 채운다
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArtistQueryService {
	private static final int SIMILAR_ARTIST_LIMIT = 10;

	private final ArtistRepository artistRepository;
	private final AlbumArtistRepository albumArtistRepository;
	private final TrackArtistRepository trackArtistRepository;
	private final RatingQueryRepository ratingQueryRepository;
	private final SimilarArtistRepository similarArtistRepository;

	/**
	 * DB 저장 상태.
	 * @return 없으면 empty, 있으면 아티스트 상세로 동기화됐는지(detail_synced_at)
	 */
	public Optional<Boolean> findSyncState(String appleId) {
		return artistRepository.findByAppleId(appleId).map(artist -> artist.getDetailSyncedAt() != null);
	}

	/**
	 * @param detail Apple 아티스트 상세. null이면 DB 정보만으로 만든다 (호출한 쪽에서 partial 표시)
	 */
	public Optional<ArtistResponse> build(String appleId, Long userId, CatalogArtistDetail detail) {
		return artistRepository.findWithGenreByAppleId(appleId)
			.map(artist -> detail != null ? fromApple(artist, userId, detail) : fromDb(artist, userId));
	}

	/** Apple 앨범 목록 → 응답 항목 (DB에 있는 앨범만 별점, 쿼리 1번) */
	public List<ArtistAlbumItem> toAlbumItems(List<CatalogAlbum> albums) {
		Map<String, RatingSummary> ratings = ratingQueryRepository.findAlbumRatingsByAppleIds(
			albums.stream().map(CatalogAlbum::appleId).toList());

		return albums.stream()
			.map(a -> new ArtistAlbumItem(a.appleId(), a.title(), a.releaseDate(), a.single(), a.artworkUrl(),
				ratings.get(a.appleId())))
			.toList();
	}

	private ArtistResponse fromApple(Artist artist, Long userId, CatalogArtistDetail detail) {
		List<TrackCard.Track> tracks = detail.topTracks().stream()
			.map(t -> new TrackCard.Track(t.appleId(), t.title(), t.artistName(), t.albumName(), t.artworkUrl(),
				t.available() ? t.previewUrl() : null))
			.toList();
		List<ArtistCard> similar = detail.similarArtists().stream()
			.map(a -> new ArtistCard(a.appleId(), a.name(), a.artworkUrl()))
			.toList();

		return response(artist, userId, toTrackCards(tracks, userId), toAlbumItems(detail.albums()),
			AlbumsCursor.encode(detail.albumsNextOffset()), similar);
	}

	/** Apple 장애 시: DB에 저장된 곡(최신 5곡)·앨범·비슷한 아티스트로 채운다. 다음 페이지는 알 수 없어 cursor 없음 */
	private ArtistResponse fromDb(Artist artist, Long userId) {
		List<TrackCard.Track> tracks = trackArtistRepository.findAllWithTrackByArtistId(artist.getId()).stream()
			.map(TrackArtist::getTrack)
			.map(this::toTrackSummary)
			.toList();
		List<ArtistAlbumItem> albums = toDbAlbumItems(albumArtistRepository.findAlbumsByArtistId(artist.getId()));
		List<ArtistCard> similar = similarArtistRepository.findSimilarArtists(artist.getId(), SIMILAR_ARTIST_LIMIT);

		return response(artist, userId, toTrackCards(tracks, userId), albums, null, similar);
	}

	private ArtistResponse response(Artist artist, Long userId, List<TrackCard> topTracks,
		List<ArtistAlbumItem> albums, String albumsNextCursor, List<ArtistCard> similarArtists) {
		return new ArtistResponse(
			artist.getId(),
			artist.getAppleId(),
			artist.getName(),
			artist.getArtworkUrl(),
			artist.getAppleUrl(),
			List.of(GenreSummary.from(artist.getGenre())),
			ratingQueryRepository.findArtistStats(artist.getId()),
			ratingQueryRepository.isFollowingArtist(userId, artist.getId()),
			topTracks,
			albums,
			albumsNextCursor,
			similarArtists,
			false
		);
	}

	/** 곡 목록에 별점·내 별점을 Apple ID로 한 번에 붙인다 (DB에 없는 곡은 rating null) */
	private List<TrackCard> toTrackCards(List<TrackCard.Track> tracks, Long userId) {
		List<String> appleIds = tracks.stream().map(TrackCard.Track::appleId).toList();
		Map<String, RatingSummary> ratings = ratingQueryRepository.findTrackRatingsByAppleIds(appleIds);
		Map<String, Integer> myScores = ratingQueryRepository.findMyTrackScoresByAppleIds(userId, appleIds);

		return tracks.stream()
			.map(t -> new TrackCard(t, ratings.get(t.appleId()), myScores.get(t.appleId())))
			.toList();
	}

	private TrackCard.Track toTrackSummary(Track track) {
		Album album = track.getAlbum();
		return new TrackCard.Track(track.getAppleId(), track.getTitle(), track.getArtistDisplayName(),
			album.getTitle(), album.getArtworkUrl(), track.isAvailable() ? track.getPreviewUrl() : null);
	}

	private List<ArtistAlbumItem> toDbAlbumItems(List<Album> albums) {
		Map<String, RatingSummary> ratings = ratingQueryRepository.findAlbumRatingsByAppleIds(
			albums.stream().map(Album::getAppleId).toList());

		return albums.stream()
			.map(a -> new ArtistAlbumItem(a.getAppleId(), a.getTitle(), a.getReleaseDate(), a.isSingle(),
				a.getArtworkUrl(), ratings.get(a.getAppleId())))
			.toList();
	}
}
