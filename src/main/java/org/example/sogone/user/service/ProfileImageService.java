package org.example.sogone.user.service;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.image.ImageResizer;
import org.example.sogone.image.ImageStorage;
import org.example.sogone.redis.FixedWindowRateLimiter;
import org.example.sogone.user.repository.MeQueryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;

/**
 * 프로필 이미지 업로드와 정리 (API 문서 2-7).
 * 파일 경로에 사용자 id를 넣고 본인 경로의 파일만 지운다
 * (프로필에 다른 사용자의 이미지 주소를 넣은 뒤 바꿔서 그 이미지를 지우는 것을 막는다)
 */
@Service
@RequiredArgsConstructor
public class ProfileImageService {
	private static final long MAX_BYTES = 10L * 1024 * 1024;
	private static final int MAX_SIDE = 512;
	private static final int MAX_UPLOADS = 10;
	private static final Duration WINDOW = Duration.ofHours(1);

	private final ImageResizer imageResizer;
	private final ImageStorage imageStorage;
	private final FixedWindowRateLimiter rateLimiter;
	private final MeQueryRepository meQueryRepository;

	/** 줄여서 올리고 프로필 주소를 바꾼다. 저장소 호출이 있어 트랜잭션을 잡지 않는다 */
	public void upload(Long userId, MultipartFile file) {
		if (file.getSize() > MAX_BYTES) {
			throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
		}
		rateLimiter.check("rate:profile-image:" + userId, MAX_UPLOADS, WINDOW);

		byte[] jpeg = imageResizer.toJpeg(read(file), MAX_SIDE);
		String key = prefix(userId) + UUID.randomUUID() + ".jpg";
		String url = imageStorage.putJpeg(key, jpeg);
		String previous;
		try {
			previous = meQueryRepository.replaceProfileImage(userId, url);
		} catch (RuntimeException e) {
			imageStorage.delete(key);   // 저장하지 못한 주소의 파일을 남기지 않는다
			throw e;
		}
		deleteOwn(userId, previous);
	}

	/** 프로필에서 빠진 이미지를 커밋된 뒤에 지운다 (롤백되면 지우지 않는다) */
	@Transactional(propagation = Propagation.MANDATORY)
	public void deleteAfterCommit(Long userId, String url) {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				deleteOwn(userId, url);
			}
		});
	}

	private void deleteOwn(Long userId, String url) {
		imageStorage.keyOf(url).filter(key -> key.startsWith(prefix(userId))).ifPresent(imageStorage::delete);
	}

	private static String prefix(Long userId) {
		return "profiles/" + userId + "/";
	}

	private static byte[] read(MultipartFile file) {
		try {
			return file.getBytes();
		} catch (IOException e) {
			throw new BusinessException(ErrorCode.INVALID_IMAGE);
		}
	}
}
