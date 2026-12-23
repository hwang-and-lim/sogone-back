package org.example.sogone.auth.social;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("oauth")
public record OAuthProperties(Kakao kakao, Google google, Apple apple) {
	/** @param redirectUris 허용할 웹 콜백 주소. 요청에 주소가 없으면 첫 번째를 쓴다 */
	public record Kakao(long appId, String restApiKey, String clientSecret, List<String> redirectUris) {
	}

	public record Google(List<String> clientIds) {
	}

	public record Apple(List<String> clientIds) {
	}
}
