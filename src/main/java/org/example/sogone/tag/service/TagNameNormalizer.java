package org.example.sogone.tag.service;

import java.util.List;
import java.util.Locale;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;

/**
 * 태그 이름 정리 규칙 (API 문서 7-2): 앞뒤 공백 제거, 영문 소문자, 연속 공백은 하나, 앞의 '#' 제거.
 * 정리한 뒤 1~15자가 아니거나 금지어가 들어 있으면 400 INVALID_TAG
 */
public final class TagNameNormalizer {
	public static final int MAX_LENGTH = 15;
	// 운영하며 늘려 갈 최소 목록 (욕설·광고). 부분 일치로 막는다
	private static final List<String> BANNED = List.of("씨발", "시발", "병신", "개새끼", "좆", "fuck", "shit",
		"http", "www.", ".com", "카톡", "텔레그램", "광고", "홍보");

	private TagNameNormalizer() {
	}

	public static String normalize(String raw) {
		if (raw == null) {
			throw new BusinessException(ErrorCode.INVALID_TAG);
		}
		String name = raw.strip().replaceFirst("^#+", "").strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
		int length = name.codePointCount(0, name.length());
		if (length < 1 || length > MAX_LENGTH || BANNED.stream().anyMatch(name::contains)) {
			throw new BusinessException(ErrorCode.INVALID_TAG);
		}
		return name;
	}
}
