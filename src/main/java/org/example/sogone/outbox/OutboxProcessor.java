package org.example.sogone.outbox;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.extern.slf4j.Slf4j;

/**
 * outbox 이벤트 발행 배치.
 * 이벤트 하나씩 자기 트랜잭션에서 잠그고(SKIP LOCKED) 처리기를 부른 뒤 발행 표시를 남긴다 (한 번만 처리).
 * 처리기가 실패하면 그 트랜잭션은 롤백되고, 별도 트랜잭션에서 재시도 시각을 기록한다.
 * 재시도는 30초 → 1분 → 2분 … (최대 1시간) 간격이고, 8번 넘게 실패하면 failed_at을 남기고 포기한다
 */
@Slf4j
@Component
public class OutboxProcessor {
	static final int BATCH_SIZE = 50;
	static final int MAX_ATTEMPTS = 8;
	static final Duration BASE_DELAY = Duration.ofSeconds(30);
	static final Duration MAX_DELAY = Duration.ofHours(1);

	private final OutboxRepository outboxRepository;
	private final TransactionTemplate transactionTemplate;
	private final Map<String, OutboxEventHandler> handlers = new HashMap<>();

	public OutboxProcessor(OutboxRepository outboxRepository, TransactionTemplate transactionTemplate,
		List<OutboxEventHandler> handlers) {
		this.outboxRepository = outboxRepository;
		this.transactionTemplate = transactionTemplate;
		handlers.forEach(handler -> handler.eventTypes().forEach(type -> this.handlers.put(type, handler)));
	}

	@Scheduled(fixedDelayString = "${outbox.poll-interval:PT5S}", initialDelayString = "${outbox.poll-interval:PT5S}")
	public void run() {
		int processed;
		do {
			processed = processBatch();
		} while (processed == BATCH_SIZE);   // 밀린 이벤트가 많으면 이어서 처리
	}

	/** 처리할 차례인 이벤트를 최대 BATCH_SIZE개 처리한다. @return 꺼낸 이벤트 수 */
	public int processBatch() {
		int count = 0;
		while (count < BATCH_SIZE && processNext()) {
			count++;
		}
		return count;
	}

	/** @return 꺼낸 이벤트가 있었으면 true */
	private boolean processNext() {
		try {
			Boolean found = transactionTemplate.execute(status -> {
				List<OutboxEvent> events = outboxRepository.lockDue(1);
				if (events.isEmpty()) {
					return false;
				}
				handle(events.getFirst());
				outboxRepository.markPublished(events.getFirst().id());
				return true;
			});
			return Boolean.TRUE.equals(found);
		} catch (Failure failure) {
			transactionTemplate.executeWithoutResult(status -> recordFailure(failure.event, failure.getCause()));
			return true;
		}
	}

	private void handle(OutboxEvent event) {
		OutboxEventHandler handler = handlers.get(event.eventType());
		if (handler == null) {
			throw new Failure(event, new IllegalStateException("처리기 없음: " + event.eventType()));
		}
		try {
			handler.handle(event);
		} catch (Exception e) {
			throw new Failure(event, e);
		}
	}

	private void recordFailure(OutboxEvent event, Throwable e) {
		int attempts = event.retryCount() + 1;
		boolean noHandler = e instanceof IllegalStateException && e.getMessage().startsWith("처리기 없음");
		if (noHandler || attempts >= MAX_ATTEMPTS) {
			log.error("outbox 처리 포기: id={}, type={}, 시도 {}번", event.id(), event.eventType(), attempts, e);
			outboxRepository.markFailed(event.id(), e.toString());
		} else {
			Duration delay = backoff(attempts);
			log.warn("outbox 처리 실패, {} 뒤 다시 시도: id={}, type={}, {}", delay, event.id(), event.eventType(),
				e.toString());
			outboxRepository.scheduleRetry(event.id(), delay, e.toString());
		}
	}

	/** 처리 실패를 트랜잭션 밖으로 전달 (롤백을 일으킨다) */
	private static class Failure extends RuntimeException {
		private final transient OutboxEvent event;

		Failure(OutboxEvent event, Throwable cause) {
			super(cause);
			this.event = event;
		}
	}

	/** n번째 실패 뒤 대기: 30초 × 2^(n-1), 최대 1시간 */
	static Duration backoff(int attempts) {
		Duration delay = BASE_DELAY.multipliedBy(1L << Math.min(attempts - 1, 20));
		return delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay;
	}
}
