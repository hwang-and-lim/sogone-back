package org.example.sogone.exception;

import java.time.Instant;

import lombok.Getter;

/** 이용 제한 중인 사용자의 쓰기 요청 → 403 USER_RESTRICTED + restrictedUntil (영구면 null) */
@Getter
public class UserRestrictedException extends BusinessException {
	private final Instant restrictedUntil;

	public UserRestrictedException(Instant restrictedUntil) {
		super(ErrorCode.USER_RESTRICTED);
		this.restrictedUntil = restrictedUntil;
	}
}
