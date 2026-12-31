package org.example.sogone.image;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;

import org.example.sogone.exception.BusinessException;
import org.example.sogone.exception.ErrorCode;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** 이미지 저장소 (Cloudflare R2). S3와 같은 방식이라 주소와 키만 바꾸면 S3에서도 쓸 수 있다 */
@Slf4j
@Component
public class ImageStorage {
	// 파일마다 이름이 달라 오래 캐시해도 되지만, 지운 이미지가 오래 보이지 않게 하루로 둔다
	private static final String CACHE_CONTROL = "public, max-age=86400";

	private final ImageStorageProperties properties;
	private final S3Client client;   // 설정 전이면 null

	public ImageStorage(ImageStorageProperties properties) {
		this.properties = properties;
		this.client = properties.configured() ? createClient(properties) : null;
	}

	/**
	 * JPG를 올린다.
	 * @return 이미지를 볼 수 있는 주소
	 * @throws BusinessException 설정 전이거나 저장소 장애면 EXTERNAL_API_UNAVAILABLE
	 */
	public String putJpeg(String key, byte[] content) {
		if (client == null) {
			log.warn("이미지 저장소가 설정되지 않아 업로드할 수 없음");
			throw new BusinessException(ErrorCode.EXTERNAL_API_UNAVAILABLE);
		}
		try {
			client.putObject(b -> b.bucket(properties.bucket()).key(key).contentType("image/jpeg")
				.cacheControl(CACHE_CONTROL), RequestBody.fromBytes(content));
		} catch (SdkException e) {
			log.error("이미지 업로드 실패: {}", key, e);
			throw new BusinessException(ErrorCode.EXTERNAL_API_UNAVAILABLE);
		}
		return publicPrefix() + key;
	}

	/** 지운다. 실패해도 사용자 요청을 막지 않고 로그만 남긴다 */
	public void delete(String key) {
		if (client == null) {
			return;
		}
		try {
			client.deleteObject(b -> b.bucket(properties.bucket()).key(key));
		} catch (SdkException e) {
			log.warn("이미지 삭제 실패: {}", key, e);
		}
	}

	/** 우리 저장소의 주소면 파일 경로(key), 아니면 empty */
	public Optional<String> keyOf(String url) {
		return client != null && url != null && url.startsWith(publicPrefix())
			? Optional.of(url.substring(publicPrefix().length())) : Optional.empty();
	}

	@PreDestroy
	void close() {
		if (client != null) {
			client.close();
		}
	}

	private String publicPrefix() {
		return properties.publicUrl().strip().replaceAll("/+$", "") + "/";
	}

	private static S3Client createClient(ImageStorageProperties properties) {
		return S3Client.builder()
			.endpointOverride(URI.create(properties.endpoint().strip()))
			.region(Region.of("auto"))
			.forcePathStyle(true)
			.serviceConfiguration(c -> c.chunkedEncodingEnabled(false))   // AWS 전용 방식으로 감싸지 않고 원본 그대로 보낸다
			.credentialsProvider(StaticCredentialsProvider.create(
				AwsBasicCredentials.create(properties.accessKey().strip(), properties.secretKey().strip())))
			// R2가 지원하지 않는 추가 체크섬을 보내지 않는다
			.requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
			.responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
			.httpClientBuilder(UrlConnectionHttpClient.builder()
				.connectionTimeout(Duration.ofSeconds(3)).socketTimeout(Duration.ofSeconds(10)))
			.overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(20)))
			.build();
	}
}
