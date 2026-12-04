package org.example.sogone.push.client;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** 세션 플랫폼에 맞는 발송기로 보낸다: IOS → APNs, ANDROID·WEB → FCM */
@Component
@RequiredArgsConstructor
public class PushGateway {
	private final ApnsClient apnsClient;
	private final FcmClient fcmClient;

	public PushResult send(String platform, PushMessage message) {
		return "IOS".equals(platform) ? apnsClient.send(message) : fcmClient.send(message);
	}
}
