package org.example.sogone.external.appleMusic;

import java.net.http.HttpClient;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Apple Music API 호출 전용 RestClient를 생성
 */
@Configuration
public class AppleMusicConfig {
	@Bean
	RestClient appleMusicRestClient(
		RestClient.Builder builder,
		AppleMusicProperties properties,
		AppleMusicTokenProvider tokenProvider
	) {
		HttpClient httpClient = HttpClient.newBuilder()
			.connectTimeout(properties.connectTimeout())
			.build();

		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.readTimeout());

		return builder.clone()
			.baseUrl(properties.baseUrl())
			.requestFactory(requestFactory)
			.defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
			.requestInterceptor(developerTokenInterceptor(tokenProvider))
			.build();
	}

	@Bean
	AppleMusicApi appleMusicApi(RestClient appleMusicRestClient) {
		RestClientAdapter adapter = RestClientAdapter.create(appleMusicRestClient);

		return HttpServiceProxyFactory.builderFor(adapter)
			.build()
			.createClient(AppleMusicApi.class);
	}

	private ClientHttpRequestInterceptor developerTokenInterceptor(AppleMusicTokenProvider tokenProvider) {
		return ((request, body, execution) -> {
			request.getHeaders().setBearerAuth(tokenProvider.getToken());

			return execution.execute(request, body);
		});
	}
}
