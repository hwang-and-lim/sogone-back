package org.example.sogone.music.service;

import java.util.List;
import java.util.Optional;

import org.example.sogone.music.dto.ArtistResponse;
import org.example.sogone.music.entity.Album;
import org.example.sogone.music.entity.Artist;
import org.example.sogone.music.entity.TrackArtist;
import org.example.sogone.music.repository.AlbumArtistRepository;
import org.example.sogone.music.repository.ArtistRepository;
import org.example.sogone.music.repository.TrackArtistRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArtistQueryService {
	private final ArtistRepository artistRepository;
	private final AlbumArtistRepository albumArtistRepository;
	private final TrackArtistRepository trackArtistRepository;

	/**
	 * DB의 아티스트 + 완전성. 아티스트 상세로 동기화된(detail_synced_at이 있는) 아티스트만 완전하다.
	 * 곡·앨범 저장으로만 생긴 아티스트는 이미지가 없고 앨범도 일부뿐 → ArtistService가 Apple에서 보충
	 */
	public Optional<CatalogLookup<ArtistResponse>> findByAppleId(String appleId) {
		return artistRepository.findWithGenreByAppleId(appleId)
			.map(artist -> new CatalogLookup<>(toResponse(artist), artist.getDetailSyncedAt() != null));
	}

	private ArtistResponse toResponse(Artist artist) {
		List<Album> albums = albumArtistRepository.findAlbumsByArtistId(artist.getId());
		// track은 fetch join으로 이미 로딩됨 → ArtistResponse에서 곡 정보를 꺼내도 추가 쿼리 없음
		List<TrackArtist> tracks = trackArtistRepository.findAllWithTrackByArtistId(artist.getId());

		return ArtistResponse.from(artist, albums, tracks);
	}
}
