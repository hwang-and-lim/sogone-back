package org.example.sogone.push.client;

/** 발송 결과. 다시 시도할 만한 실패는 PushSendException으로 던진다 */
public enum PushResult {
	SENT,
	/** 만료·삭제된 토큰 → 세션의 push_token을 비운다 */
	INVALID_TOKEN,
	/** 키가 없어 로그만 남김 */
	SKIPPED
}
