package org.example.sogone.music.dto;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;

/**
 * 디스코그래피 cursor. Apple은 페이지 번호 대신 next 링크(offset)를 주므로 offset을 감싸서 앱에 준다.
 * 형식: {"offset":25} 를 URL-safe Base64(패딩 없음)로 인코딩 → "eyJvZmZzZXQiOjI1fQ"
 * 앱은 cursor 안을 해석하지 않고 그대로 돌려보내기만 한다
 */
public final class AlbumsCursor {
	private static final Pattern OFFSET = Pattern.compile("^\\{\"offset\":(\\d{1,6})}$");

	private AlbumsCursor() {
	}

	/** offset → cursor. offset이 null(마지막 페이지)이면 null */
	public static String encode(Integer offset) {
		if (offset == null) {
			return null;
		}
		String json = "{\"offset\":" + offset + "}";
		return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
	}

	/** cursor → offset. cursor가 없으면 0(첫 페이지), 형식이 틀리면 400 INVALID_INPUT */
	public static int decode(String cursor) {
		if (cursor == null || cursor.isBlank()) {
			return 0;
		}
		try {
			String json = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
			Matcher matcher = OFFSET.matcher(json);
			if (matcher.matches()) {
				return Integer.parseInt(matcher.group(1));
			}
		} catch (IllegalArgumentException e) {
			// Base64 형식 오류 → 아래에서 400
		}
		throw new BusinessException(ErrorCode.INVALID_INPUT);
	}
}
