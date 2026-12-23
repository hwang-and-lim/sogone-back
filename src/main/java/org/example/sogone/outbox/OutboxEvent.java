package org.example.sogone.outbox;

/** 처리할 outbox 이벤트 (payload는 JSON 문자열) */
public record OutboxEvent(Long id, String aggregateType, String aggregateId, String eventType, String payload,
                          int retryCount) {
}
