package org.example.sogone.user.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.example.sogone.exception.UserRestrictedException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * "로그인·제한 불가" API 앞에서 이용 제한을 확인한다 (API 문서 0-3).
 * 글·댓글·리뷰 쓰기, 좋아요, 태그 달기, 컬렉션 만들기에서 쓴다.
 * 제한 기간이 지났으면(restricted_until < now) 만료 배치가 상태를 풀기 전이라도 허용한다
 */
@Component
@RequiredArgsConstructor
public class UserRestrictionGuard {
	private final NamedParameterJdbcTemplate jdbc;

	public void assertCanWrite(Long userId) {
		Map<String, Object> row = jdbc.query(
				"SELECT status, restricted_until FROM users WHERE id = :id",
				Map.of("id", userId), (rs, n) -> Map.<String, Object>of(
					"status", rs.getString("status"),
					"until", rs.getTimestamp("restricted_until") == null ? "" : rs.getTimestamp("restricted_until")))
			.stream().findFirst()
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		String status = (String)row.get("status");
		if ("DELETED".equals(status)) {
			throw new BusinessException(ErrorCode.USER_NOT_FOUND);
		}
		if ("RESTRICTED".equals(status)) {
			Instant until = row.get("until") instanceof Timestamp ts ? ts.toInstant() : null;
			if (until == null || until.isAfter(Instant.now())) {
				throw new UserRestrictedException(until);   // until == null → 영구 제한
			}
		}
	}
}
