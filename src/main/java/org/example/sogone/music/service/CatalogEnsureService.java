package org.example.sogone.music.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.music.entity.Album;
import org.example.sogone.music.entity.Artist;
import org.example.sogone.music.entity.Track;
import org.example.sogone.music.repository.AlbumRepository;
import org.example.sogone.music.repository.ArtistRepository;
import org.example.sogone.music.repository.TrackRepository;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 * 곡·앨범·아티스트의 DB id를 돌려준다. DB에 없으면 Apple에서 받아 먼저 저장한다
 * (평가·팔로우·인생곡처럼 "DB에 있어야 하는" 쓰기 앞에서 쓴다, 기획서 6.2).
 * Apple에 없으면 404, Apple 장애면 503. 트랜잭션 밖에서 호출한다 (Apple 호출 중 DB 트랜잭션을 잡지 않게)
 */
@Service
@RequiredArgsConstructor
public class CatalogEnsureService {
	private final TrackRepository trackRepository;
	private final AlbumRepository albumRepository;
	private final ArtistRepository artistRepository;
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;

	public Long ensureTrack(String appleId) {
		return trackRepository.findWithAlbumByAppleId(appleId)
			.map(Track::getId)
			.orElseGet(() -> catalogUpsertService.trackUpsert(appleMusicClient.getTrack(appleId)
				.orElseThrow(() -> new BusinessException(ErrorCode.TRACK_NOT_FOUND))));
	}

	public Long ensureAlbum(String appleId) {
		return albumRepository.findByAppleId(appleId)
			.map(Album::getId)
			.orElseGet(() -> catalogUpsertService.albumUpsert(appleMusicClient.getAlbum(appleId)
				.orElseThrow(() -> new BusinessException(ErrorCode.ALBUM_NOT_FOUND))));
	}

	public Long ensureArtist(String appleId) {
		return artistRepository.findByAppleId(appleId)
			.map(Artist::getId)
			.orElseGet(() -> catalogUpsertService.artistUpsert(appleMusicClient.getArtist(appleId)
				.orElseThrow(() -> new BusinessException(ErrorCode.ARTIST_NOT_FOUND))));
	}
}
