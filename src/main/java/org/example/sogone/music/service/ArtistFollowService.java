package org.example.sogone.music.service;

import org.example.sogone.music.entity.Artist;
import org.example.sogone.music.repository.ArtistFollowRepository;
import org.example.sogone.music.repository.ArtistRepository;
import org.example.sogone.outbox.ArtistTracksEvents;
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
	private final TransactionTemplate transactionTemplate;
	private final CatalogEnsureService catalogEnsureService;
	private final ArtistTracksEvents artistTracksEvents;

	public void follow(Long userId, String appleId) {
		Long artistId = catalogEnsureService.ensureArtist(appleId);

		transactionTemplate.executeWithoutResult(status -> {
			if (artistFollowRepository.follow(userId, artistId, SOURCE_ARTIST_PAGE)) {
				artistFollowRepository.incrementFollowerCount(artistId);
				artistTracksEvents.requestForUser(appleId, userId);   // 추천에 쓸 인기곡 저장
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

}
