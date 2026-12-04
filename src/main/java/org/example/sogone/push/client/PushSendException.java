package org.example.sogone.push.client;

/** 다시 시도할 만한 발송 실패 (네트워크, 5xx, 429 등) */
public class PushSendException extends RuntimeException {
	public PushSendException(String message) {
		super(message);
	}

	public PushSendException(String message, Throwable cause) {
		super(message, cause);
	}
}
