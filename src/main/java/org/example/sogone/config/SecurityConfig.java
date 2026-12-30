package org.example.sogone.config;

import java.util.List;

import org.example.sogone.security.jwt.JwtAccessDeniedHandler;
import org.example.sogone.security.jwt.JwtAuthenticationEntryPoint;
import org.example.sogone.security.jwt.JwtTokenAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import lombok.RequiredArgsConstructor;

@Configuration
@RequiredArgsConstructor
@EnableWebSecurity
public class SecurityConfig {
	private final JwtTokenAuthenticationFilter jwtTokenAuthenticationFilter;
	private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
	private final JwtAccessDeniedHandler jwtAccessDeniedHandler;

	/** API 문서에서 "공개"인 조회 API */
	private static final String[] PUBLIC_GET_PATHS = {
		"/api/tracks/**", "/api/albums/**", "/api/charts/**", "/api/artists/**", "/api/genres", "/api/genres/**",
		"/api/search", "/api/users/**", "/api/tags/*/tracks", "/api/posts/**",
		"/api/collections", "/api/collections/**"
	};

	/**
	 * 공개 API 접근 규칙: 토큰이 없으면 통과, 정상 토큰이면 통과(로그인 사용자로 처리).
	 * 토큰을 보냈는데 만료·위조면 거부 → 401 TOKEN_EXPIRED / INVALID_TOKEN.
	 * 그냥 통과시키면 만료된 토큰을 보낸 앱이 refresh 없이 "내 별점"이 빠진 응답을 받게 된다
	 */
	private static final AuthorizationManager<RequestAuthorizationContext> PUBLIC_UNLESS_BAD_TOKEN =
		(authentication, context) -> new AuthorizationDecision(
			context.getRequest().getAttribute(JwtTokenAuthenticationFilter.AUTH_ERROR) == null);

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) {
		http
			.cors(Customizer.withDefaults())
			.csrf(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.httpBasic(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.exceptionHandling(exception -> exception
				.authenticationEntryPoint(jwtAuthenticationEntryPoint)
				.accessDeniedHandler(jwtAccessDeniedHandler))
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/error").permitAll()
				.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
				// /api/auth 중 로그인이 필요한 API. 아래 permitAll보다 먼저 있어야 한다
				.requestMatchers("/api/auth/logout-all", "/api/auth/password/reset").authenticated()
				.requestMatchers("/api/auth/**").permitAll()
				// Swagger 문서 (운영에서는 SWAGGER_ENABLED=false로 꺼서 경로 자체가 없음)
				.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
				.requestMatchers("/api/admin/**").hasRole("ADMIN")
				// 공개 API: 토큰 없이 호출 가능, 토큰이 있으면 사용자 식별(내 별점 등)
				.requestMatchers(HttpMethod.GET, PUBLIC_GET_PATHS).access(PUBLIC_UNLESS_BAD_TOKEN)
				.anyRequest().authenticated()
			)
			.addFilterBefore(jwtTokenAuthenticationFilter,
				UsernamePasswordAuthenticationFilter.class);

		return http.build();
	}

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	public CorsConfigurationSource corsConfigurationSource(
		@Value("${app.cors.allowed-origins}") List<String> origins
	) {
		CorsConfiguration config = new CorsConfiguration();
		config.setAllowedOrigins(origins);
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
		config.setAllowCredentials(true);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", config);

		return source;
	}
}
