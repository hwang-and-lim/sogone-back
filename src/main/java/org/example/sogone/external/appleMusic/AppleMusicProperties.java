package org.example.sogone.external.appleMusic;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Apple Music API를 호출할때 사용할 설정들을 담음
 *
 * @param teamId
 * @param keyId
 * @param privateKey
 * @param baseUrl
 * @param storefront
 * @param language
 * @param tokenTTL
 * @param connectTimeout
 * @param readTimeout
 */
@Validated
@ConfigurationProperties("apple.music")
public record AppleMusicProperties(
	@NotBlank String teamId,
	@NotBlank String keyId,
	@NotBlank String privateKey,
	@DefaultValue("https://api.music.apple.com") String baseUrl,
	@DefaultValue("kr") String storefront,
	@DefaultValue("ko-KR") String language,
	@DefaultValue("24h") @NotNull Duration tokenTTL,
	@DefaultValue("3s") @NotNull Duration connectTimeout,
	@DefaultValue("3s") @NotNull Duration readTimeout
) {
	@Override
	public String toString() {
		return "AppleMusicProperties[teamId=%s, keyId=%s, privatekey=****, baseUrl=%s, storefront=%s, language=%s]"
			.formatted(teamId, keyId, baseUrl, storefront, language);
	}
}
