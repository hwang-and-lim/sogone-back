package org.example.sogone.push.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 푸시 발송 설정. 값이 비어 있으면 그 플랫폼은 실제로 보내지 않고 로그만 남긴다 (로컬·테스트).
 *
 * @param fcm  Android·웹 (Firebase Cloud Messaging HTTP v1)
 * @param apns iOS (Apple Push Notification service, 토큰(.p8) 인증)
 */
@ConfigurationProperties(prefix = "push")
public record PushProperties(Fcm fcm, Apns apns) {

	public PushProperties {
		fcm = fcm == null ? new Fcm(null, null, null) : fcm;
		apns = apns == null ? new Apns(null, null, null, null, false, null) : apns;
	}

	/**
	 * @param serviceAccount 서비스 계정 JSON을 Base64로 인코딩한 값
	 * @param baseUrl        기본 https://fcm.googleapis.com (테스트에서 바꿈)
	 */
	public record Fcm(String projectId, String serviceAccount, String baseUrl) {
		public boolean configured() {
			return hasText(projectId) && hasText(serviceAccount);
		}

		public String baseUrlOrDefault() {
			return hasText(baseUrl) ? baseUrl : "https://fcm.googleapis.com";
		}
	}

	/**
	 * @param privateKey .p8 키 내용을 Base64로 인코딩한 값
	 * @param sandbox    true면 개발용 서버 (api.sandbox.push.apple.com)
	 * @param baseUrl    지정하면 sandbox 대신 이 주소 (테스트용)
	 */
	public record Apns(String teamId, String keyId, String bundleId, String privateKey, boolean sandbox,
	                   String baseUrl) {
		public boolean configured() {
			return hasText(teamId) && hasText(keyId) && hasText(bundleId) && hasText(privateKey);
		}

		public String baseUrlOrDefault() {
			if (hasText(baseUrl)) {
				return baseUrl;
			}
			return sandbox ? "https://api.sandbox.push.apple.com" : "https://api.push.apple.com";
		}
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}
}
