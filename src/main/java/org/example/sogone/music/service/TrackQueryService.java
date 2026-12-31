package org.example.sogone.music.service;

import java.util.List;
import java.util.Optional;

import org.example.sogone.music.dto.MyRating;
import org.example.sogone.music.dto.RatingDetail;
import org.example.sogone.music.dto.TrackResponse;
import org.example.sogone.music.entity.Track;
import org.example.sogone.music.entity.TrackArtist;
import org.example.sogone.music.entity.TrackGenre;
import org.example.sogone.music.repository.TrackArtistRepository;
import org.example.sogone.music.repository.TrackGenreRepository;
import org.example.sogone.music.repository.RatingQueryRepository;
import org.example.sogone.music.repository.TrackRepository;
import org.example.sogone.tag.repository.TagQueryRepository;
import org.example.sogone.tag.repository.TagRepository;
import org.example.sogone.taste.service.SimilarTrackService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrackQueryService {
	private static final int SIMILAR_SIZE = 10;
	private static final int TOP_TAG_SIZE = 5;

	private final TrackRepository trackRepository;
	private final TrackArtistRepository trackArtistRepository;
	private final TrackGenreRepository trackGenreRepository;
	private final RatingQueryRepository ratingQueryRepository;
	private final TagRepository tagRepository;
	private final TagQueryRepository tagQueryRepository;
	private final SimilarTrackService similarTrackService;

	/**
	 * DB의 곡 + 완전성. 앨범 상세로만 저장된 곡은 track_artists가 비어 있어 불완전하다
	 */
	/**
	 * @param userId 로그인 사용자 (비로그인이면 null → myRating·myTags 없음)
	 */
	public Optional<CatalogLookup<TrackResponse>> findByAppleId(String appleId, Long userId) {
		return trackRepository.findWithAlbumByAppleId(appleId)
			.map(track -> toResponse(track, userId))
			.map(response -> new CatalogLookup<>(response, !response.artists().isEmpty()));
	}

	private TrackResponse toResponse(Track track, Long userId) {
		List<TrackArtist> artists = trackArtistRepository.findAllWithArtistByTrackId(track.getId());
		List<TrackGenre> genres = trackGenreRepository.findWithGenreByTrackId(track.getId());

		// 별점은 Apple과 상관없이 늘 DB에서 붙인다 (partial 응답에도 포함)
		RatingDetail rating = ratingQueryRepository.findTrackRating(track.getId());
		MyRating myRating = ratingQueryRepository.findMyTrackRating(userId, track.getId()).orElse(null);

		return TrackResponse.from(track, artists, genres, rating, myRating,
			tagRepository.findMyActiveTags(userId, track.getId()),
			tagQueryRepository.findTopTags(track.getId(), TOP_TAG_SIZE),
			similarTrackService.getSimilar(track.getAppleId(), SIMILAR_SIZE));
	}
}
