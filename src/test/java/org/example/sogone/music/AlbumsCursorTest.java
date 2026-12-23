package org.example.sogone.music;

import static org.assertj.core.api.Assertions.*;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.music.dto.AlbumsCursor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AlbumsCursorTest {

	@Test
	void offset을_API_문서와_같은_cursor로_만든다() {
		assertThat(AlbumsCursor.encode(25)).isEqualTo("eyJvZmZzZXQiOjI1fQ");   // {"offset":25}
		assertThat(AlbumsCursor.decode("eyJvZmZzZXQiOjI1fQ")).isEqualTo(25);
	}

	@Test
	void 마지막_페이지는_cursor가_null이고_cursor가_없으면_첫_페이지() {
		assertThat(AlbumsCursor.encode(null)).isNull();
		assertThat(AlbumsCursor.decode(null)).isZero();
		assertThat(AlbumsCursor.decode("")).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = {"not-base64!!", "eyJmb28iOjF9", "eyJvZmZzZXQiOi0xfQ"})   // 형식 오류, {"foo":1}, {"offset":-1}
	void 잘못된_cursor는_400(String cursor) {
		assertThatThrownBy(() -> AlbumsCursor.decode(cursor))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.INVALID_INPUT);
	}
}
