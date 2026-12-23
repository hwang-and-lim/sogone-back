package org.example.sogone.report.dto;

public enum TrackErrorType {
	WRONG_TITLE, WRONG_ALBUM, WRONG_LINK, NOT_FOUND;

	/** 바로가기 관련 오류는 어느 서비스인지 필요 */
	public boolean needsService() {
		return this == WRONG_LINK || this == NOT_FOUND;
	}
}
