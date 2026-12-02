package org.example.sogone.external.appleMusic.resilience;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;

/** Apple 5xx 응답. 일시적인 장애일 수 있어 재시도하고, 서킷 브레이커 실패로 기록한다 */
public class AppleMusicServerException extends BusinessException {
	public AppleMusicServerException() {
		super(ErrorCode.EXTERNAL_API_UNAVAILABLE);
	}
}
