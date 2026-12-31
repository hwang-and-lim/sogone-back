package org.example.sogone.image;

import java.util.stream.Stream;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 이미지 저장소 (Cloudflare R2, S3 호환). 하나라도 비어 있으면 업로드만 막힌다
 * @param publicUrl 이미지를 보여 줄 주소 (예: https://images.example.com)
 */
@ConfigurationProperties("image-storage")
public record ImageStorageProperties(String endpoint, String bucket, String accessKey, String secretKey,
                                     String publicUrl) {
	public boolean configured() {
		return Stream.of(endpoint, bucket, accessKey, secretKey, publicUrl)
			.noneMatch(value -> value == null || value.isBlank());
	}

	@Override
	public String toString() {
		return "ImageStorageProperties[configured=" + configured() + "]";   // 키가 로그에 남지 않게
	}
}
