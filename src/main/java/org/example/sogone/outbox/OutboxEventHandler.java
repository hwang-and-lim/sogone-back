package org.example.sogone.outbox;

import java.util.Set;

/**
 * outbox 이벤트 처리기. 예외를 던지면 지수 백오프로 다시 시도한다.
 * 같은 이벤트가 (재시도로) 두 번 처리될 수 있으므로 처리 내용은 다시 해도 괜찮아야 한다
 */
public interface OutboxEventHandler {
	Set<String> eventTypes();

	void handle(OutboxEvent event) throws Exception;
}
