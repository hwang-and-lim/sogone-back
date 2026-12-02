package org.example.sogone.music.service;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.external.appleMusic.AppleMusicClient;
import org.example.sogone.external.appleMusic.CatalogArtistDetail;
import org.example.sogone.music.entity.Artist;
import org.example.sogone.music.repository.ArtistFollowRepository;
import org.example.sogone.music.repository.ArtistRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

/**
 * 아티스트 팔로우·취소. 둘 다 여러 번 호출해도 결과가 같다 (204).
 * - 팔로우: DB에 없는 아티스트면 Apple에서 가져와 먼저 저장한 뒤 팔로우
 * - 팔로워 수는 팔로우 행이 실제로 바뀐 경우에만 같은 트랜잭션 안에서 증감
 * Apple 호출은 트랜잭션 밖에서 하고(TransactionTemplate으로 범위를 좁힘), DB 쓰기만 트랜잭션으로 묶는다
 */
@Service
@RequiredArgsConstructor
public class ArtistFollowService {
	static final String SOURCE_ARTIST_PAGE = "ARTIST_PAGE";

	private final ArtistRepository artistRepository;
	private final ArtistFollowRepository artistFollowRepository;
	private final AppleMusicClient appleMusicClient;
	private final CatalogUpsertService catalogUpsertService;
	private final TransactionTemplate transactionTemplate;

	public void follow(Long userId, String appleId) {
		Long artistId = findOrSaveArtist(appleId);

		transactionTemplate.executeWithoutResult(status -> {
			if (artistFollowRepository.follow(userId, artistId, SOURCE_ARTIST_PAGE)) {
				artistFollowRepository.incrementFollowerCount(artistId);
			}
		});
	}

	/** DB에 없는 아티스트는 팔로우했을 리 없으므로 아무것도 하지 않는다 (Apple 호출 없음) */
	public void unfollow(Long userId, String appleId) {
		artistRepository.findByAppleId(appleId).map(Artist::getId).ifPresent(artistId ->
			transactionTemplate.executeWithoutResult(status -> {
				if (artistFollowRepository.unfollow(userId, artistId)) {
					artistFollowRepository.decrementFollowerCount(artistId);
				}
			}));
	}

	/** DB 아티스트 id. 없으면 Apple 상세를 가져와 저장 (Apple에 없으면 404, 장애면 503) */
	private Long findOrSaveArtist(String appleId) {
		return artistRepository.findByAppleId(appleId)
			.map(Artist::getId)
			.orElseGet(() -> {
				CatalogArtistDetail detail = appleMusicClient.getArtist(appleId)
					.orElseThrow(() -> new BusinessException(ErrorCode.ARTIST_NOT_FOUND));
				return catalogUpsertService.artistUpsert(detail);
			});
	}
}
