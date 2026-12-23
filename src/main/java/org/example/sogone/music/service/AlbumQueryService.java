package org.example.sogone.music.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.music.dto.AlbumResponse;
import org.example.sogone.music.dto.MyRating;
import org.example.sogone.music.dto.RatingDetail;
import org.example.sogone.music.dto.RatingSummary;
import org.example.sogone.music.entity.Album;
import org.example.sogone.music.entity.AlbumArtist;
import org.example.sogone.music.entity.Track;
import org.example.sogone.music.repository.AlbumArtistRepository;
import org.example.sogone.music.repository.AlbumRepository;
import org.example.sogone.music.repository.RatingQueryRepository;
import org.example.sogone.music.repository.TrackRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AlbumQueryService {
	private final AlbumRepository albumRepository;
	private final AlbumArtistRepository albumArtistRepository;
	private final TrackRepository trackRepository;
	private final RatingQueryRepository ratingQueryRepository;

	/**
	 * DB의 앨범 + 완전성. 앨범 상세로 동기화된(detail_synced_at이 있는) 앨범만 완전하다.
	 * 곡 상세 조회로 함께 저장된 앨범은 수록곡이 그 곡 하나뿐 → AlbumService가 Apple에서 보충
	 */
	/**
	 * @param userId 로그인 사용자 (비로그인이면 null → 내 별점 없음)
	 */
	public Optional<CatalogLookup<AlbumResponse>> findByAppleId(String appleId, Long userId) {
		return albumRepository.findByAppleId(appleId)
			.map(album -> new CatalogLookup<>(toResponse(album, userId), album.getDetailSyncedAt() != null));
	}

	private AlbumResponse toResponse(Album album, Long userId) {
		List<AlbumArtist> artists = albumArtistRepository.findAllWithArtistByAlbumId(album.getId());
		List<Track> tracks = trackRepository.findAllByAlbumId(album.getId());

		// 수록곡 별점·내 별점: 곡 수와 상관없이 쿼리 2번 (곡마다 조회하지 않음)
		List<Long> trackIds = tracks.stream().map(Track::getId).toList();
		Map<Long, RatingSummary> trackRatings = ratingQueryRepository.findTrackRatingSummaries(trackIds);
		Map<Long, Integer> myScores = ratingQueryRepository.findMyTrackScores(userId, trackIds);

		// 앨범 자체의 별점 (Apple과 상관없이 늘 DB에서 붙인다)
		RatingDetail rating = ratingQueryRepository.findAlbumRating(album.getId());
		MyRating myRating = ratingQueryRepository.findMyAlbumRating(userId, album.getId()).orElse(null);

		return AlbumResponse.from(album, artists, tracks, trackRatings, myScores, rating, myRating);
	}
}
