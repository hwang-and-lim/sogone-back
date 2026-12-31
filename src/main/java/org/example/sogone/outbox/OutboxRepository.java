package org.example.sogone.outbox;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** outbox_events 기록·처리 상태 */
@Repository
@RequiredArgsConstructor
public class OutboxRepository {
	private static final int MAX_ERROR_LENGTH = 1000;

	private final NamedParameterJdbcTemplate jdbc;

	/** 이벤트 기록. 부르는 쪽 트랜잭션과 함께 커밋된다 */
	public void append(String aggregateType, Object aggregateId, String eventType, String payloadJson) {
		append(aggregateType, aggregateId, eventType, payloadJson, Duration.ZERO);
	}

	/** 이벤트 기록. delay가 지난 뒤에 처리한다 */
	public void append(String aggregateType, Object aggregateId, String eventType, String payloadJson, Duration delay) {
		jdbc.update("""
				INSERT INTO outbox_events (aggregate_type, aggregate_id, event_type, payload, next_attempt_at)
				VALUES (:aggregateType, :aggregateId, :eventType, CAST(:payload AS jsonb), now() + CAST(:delay AS interval))
				""", Map.of("aggregateType", aggregateType, "aggregateId", String.valueOf(aggregateId),
			"eventType", eventType, "payload", payloadJson, "delay", delay.toSeconds() + " seconds"));
	}

	/**
	 * 지금 처리할 이벤트를 잠가서 가져온다 (먼저 기록한 순서).
	 * SKIP LOCKED: 서버가 여러 대여도 같은 이벤트를 두 곳에서 동시에 처리하지 않는다
	 */
	public List<OutboxEvent> lockDue(int limit) {
		return jdbc.query("""
				SELECT id, aggregate_type, aggregate_id, event_type, payload::text AS payload, retry_count
				FROM outbox_events
				WHERE published_at IS NULL AND failed_at IS NULL AND next_attempt_at <= now()
				ORDER BY next_attempt_at, id
				LIMIT :limit
				FOR UPDATE SKIP LOCKED
				""", Map.of("limit", limit), (rs, n) -> new OutboxEvent(rs.getLong("id"), rs.getString("aggregate_type"),
			rs.getString("aggregate_id"), rs.getString("event_type"), rs.getString("payload"), rs.getInt("retry_count")));
	}

	public void markPublished(Long id) {
		jdbc.update("UPDATE outbox_events SET published_at = now() WHERE id = :id", Map.of("id", id));
	}

	public void scheduleRetry(Long id, Duration delay, String error) {
		jdbc.update("""
				UPDATE outbox_events SET retry_count = retry_count + 1,
				       next_attempt_at = now() + CAST(:delay AS interval), last_error = :error
				WHERE id = :id
				""", new MapSqlParameterSource().addValue("id", id)
			.addValue("delay", delay.toSeconds() + " seconds").addValue("error", truncate(error)));
	}

	public void markFailed(Long id, String error) {
		jdbc.update("""
				UPDATE outbox_events SET retry_count = retry_count + 1, failed_at = now(), last_error = :error WHERE id = :id
				""", new MapSqlParameterSource().addValue("id", id).addValue("error", truncate(error)));
	}

	private static String truncate(String error) {
		if (error == null) {
			return null;
		}
		return error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH);
	}
}
