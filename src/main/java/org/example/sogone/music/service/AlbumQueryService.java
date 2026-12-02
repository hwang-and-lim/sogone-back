package org.example.sogone.music.service;

import java.util.List;
import java.util.Optional;

import org.example.sogone.music.dto.AlbumResponse;
import org.example.sogone.music.entity.Album;
import org.example.sogone.music.entity.AlbumArtist;
import org.example.sogone.music.entity.Track;
import org.example.sogone.music.repository.AlbumArtistRepository;
import org.example.sogone.music.repository.AlbumRepository;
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

	/**
	 * DB의 앨범 + 완전성. 앨범 상세로 동기화된(detail_synced_at이 있는) 앨범만 완전하다.
	 * 곡 상세 조회로 함께 저장된 앨범은 수록곡이 그 곡 하나뿐 → AlbumService가 Apple에서 보충
	 */
	public Optional<CatalogLookup<AlbumResponse>> findByAppleId(String appleId) {
		return albumRepository.findByAppleId(appleId)
			.map(album -> new CatalogLookup<>(toResponse(album), album.getDetailSyncedAt() != null));
	}

	private AlbumResponse toResponse(Album album) {
		List<AlbumArtist> artists = albumArtistRepository.findAllWithArtistByAlbumId(album.getId());
		List<Track> tracks = trackRepository.findAllByAlbumId(album.getId());

		return AlbumResponse.from(album, artists, tracks);
	}
}
