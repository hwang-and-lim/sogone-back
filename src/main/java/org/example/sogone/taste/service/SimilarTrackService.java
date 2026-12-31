package org.example.sogone.taste.service;

import java.util.List;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.taste.dto.SimilarTrackItem;
import org.example.sogone.taste.repository.SimilarTrackRepository;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SimilarTrackService {
	static final int MAX_SIZE = 50;

	private final SimilarTrackRepository similarTrackRepository;

	/** 계산된 결과가 모자라면 같은 아티스트·장르의 저장된 곡으로 채운다. DB에 없는 곡은 빈 목록 */
	public List<SimilarTrackItem> getSimilar(String appleId, int size) {
		if (size < 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return similarTrackRepository.findSimilar(appleId, Math.min(size, MAX_SIZE));
	}
}
