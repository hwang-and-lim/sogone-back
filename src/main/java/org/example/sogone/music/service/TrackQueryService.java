package org.example.sogone.music.service;

import java.util.List;
import java.util.Optional;

import org.example.sogone.music.dto.TrackResponse;
import org.example.sogone.music.entity.Track;
import org.example.sogone.music.entity.TrackArtist;
import org.example.sogone.music.entity.TrackGenre;
import org.example.sogone.music.repository.TrackArtistRepository;
import org.example.sogone.music.repository.TrackGenreRepository;
import org.example.sogone.music.repository.TrackRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrackQueryService {
	private final TrackRepository trackRepository;
	private final TrackArtistRepository trackArtistRepository;
	private final TrackGenreRepository trackGenreRepository;

	public Optional<TrackResponse> findByAppleId(String appleId) {
		return trackRepository.findWithAlbumByAppleId(appleId).map(this::toResponse);
	}

	private TrackResponse toResponse(Track track) {
		List<TrackArtist> artists = trackArtistRepository.findAllWithArtistByTrackId(track.getId());
		List<TrackGenre> genres = trackGenreRepository.findWithGenreByTrackId(track.getId());

		return TrackResponse.from(track, artists, genres);
	}
}
