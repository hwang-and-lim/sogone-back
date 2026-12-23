package org.example.sogone.external.appleMusic;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;

public class AppleMusicRateLimitException extends BusinessException {
	public AppleMusicRateLimitException() {
		super(ErrorCode.EXTERNAL_API_UNAVAILABLE);
	}
}
