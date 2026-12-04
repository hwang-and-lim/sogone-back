package org.example.sogone.push.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.example.sogone.outbox.OutboxEvent;
import org.example.sogone.outbox.OutboxEventHandler;
import org.example.sogone.outbox.OutboxEventTypes;
import org.example.sogone.push.client.PushGateway;
import org.example.sogone.push.client.PushMessage;
import org.example.sogone.push.client.PushResult;
import org.example.sogone.push.repository.PushRepository;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.ObjectMapper;

/**
 * 알림 푸시 발송 (outbox PUSH_REQUESTED).
 * - 받는 사람의 push_enabled가 꺼져 있으면 보내지 않음, 좋아요·댓글·팔로우는 유형별 설정도 확인 (API 문서 13-3)
 * - 토큰이 있는 기기마다 보내고, 무효 토큰이면 그 세션의 push_token을 비움
 * - 다시 시도할 만한 실패가 있으면 예외를 던져 outbox가 재시도 (그때 이미 받은 기기에 중복될 수 있음)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PushDispatchHandler implements OutboxEventHandler {
	static final String TITLE = "소곤";

	private final PushRepository pushRepository;
	private final PushGateway pushGateway;
	private final ObjectMapper objectMapper;

	@Override
	public Set<String> eventTypes() {
		return Set.of(OutboxEventTypes.PUSH_REQUESTED);
	}

	@Override
	public void handle(OutboxEvent event) {
		long notificationId = objectMapper.readTree(event.payload()).path("notificationId").asLong();
		PushRepository.PushTarget target = pushRepository.findTarget(notificationId).orElse(null);
		if (target == null || !allowed(target)) {
			return;   // 알림이 없거나 받는 사람이 껐음 → 발송 없이 처리 완료
		}

		Map<String, String> data = new HashMap<>();
		data.put("notificationId", String.valueOf(target.notificationId()));
		data.put("type", target.type());
		if (target.targetType() != null) {
			data.put("targetType", target.targetType());
			data.put("targetId", String.valueOf(target.targetId()));
		}

		RuntimeException retryable = null;
		for (PushRepository.Device device : pushRepository.findDevices(target.userId())) {
			try {
				PushResult result = pushGateway.send(device.platform(),
					new PushMessage(device.pushToken(), TITLE, target.message(), data));
				if (result == PushResult.INVALID_TOKEN) {
					pushRepository.clearToken(device.sessionId(), device.pushToken());
					log.info("무효 푸시 토큰 비움: sessionId={}", device.sessionId());
				}
			} catch (RuntimeException e) {
				retryable = e;   // 다른 기기는 계속 보낸다
			}
		}
		if (retryable != null) {
			throw retryable;
		}
	}

	/** push_enabled가 꺼져 있으면 모두 안 보냄. 운영 알림(신고 결과·제재 등)은 유형 설정과 관계없이 보냄 */
	static boolean allowed(PushRepository.PushTarget target) {
		if (!target.pushEnabled()) {
			return false;
		}
		return switch (target.type()) {
			case "POST_LIKE", "REVIEW_LIKE", "COMMENT_LIKE" -> target.pushLike();
			case "COMMENT" -> target.pushComment();
			case "FOLLOW" -> target.pushFollow();
			default -> true;
		};
	}
}
