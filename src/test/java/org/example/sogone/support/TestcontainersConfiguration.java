package org.example.sogone.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 통합 테스트용 PostgreSQL·Redis 컨테이너.
 *
 * 테스트 클래스마다 @MockitoBean 조합이 다르면 Spring 컨텍스트가 따로 만들어지는데,
 * 컨테이너를 빈 메서드 안에서 new 하면 컨텍스트마다 컨테이너를 새로 띄우고 Flyway도 다시 돌린다.
 * → static 필드로 한 번만 만들어 모든 컨텍스트가 함께 쓴다 (테스트 시간·Docker 부담 감소).
 *
 * destroyMethod = "": 컨텍스트 하나가 닫힐 때 다른 컨텍스트가 쓰는 컨테이너를 멈추지 않게 한다.
 * 컨테이너 정리는 JVM이 끝날 때 Testcontainers(Ryuk)가 한다.
 * 컨텍스트끼리 DB를 함께 쓰므로 테스트는 고유한 id·이름으로 데이터를 만들어 서로 섞이지 않게 한다 (기존 규칙 그대로)
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {
	private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
	private static final GenericContainer<?> REDIS =
		new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

	@Bean(destroyMethod = "")
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return POSTGRES;
	}

	@Bean(destroyMethod = "")
	@ServiceConnection(name = "redis")
	GenericContainer<?> redisContainer() {
		return REDIS;
	}
}
