package org.example.sogone.external.appleMusic.resilience;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;

/**
 * Apple에 연결할 수 없음 (타임아웃, 연결 실패, 서킷 열림).
 * 타임아웃은 재시도하면 응답이 더 늦어지므로 재시도하지 않고, 서킷 브레이커 실패로만 기록한다
 */
public class AppleMusicUnavailableException extends BusinessException {
	public AppleMusicUnavailableException() {
		super(ErrorCode.EXTERNAL_API_UNAVAILABLE);
	}
}
