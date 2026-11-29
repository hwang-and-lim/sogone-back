package org.example.sogone.auth.controller;

import org.example.sogone.auth.component.AuthResponseFactory;
import org.example.sogone.auth.dto.AuthResponse;
import org.example.sogone.auth.dto.EmailSendRequestDTO;
import org.example.sogone.auth.dto.EmailVerifyCodeRequestDTO;
import org.example.sogone.auth.dto.LoginRequestDTO;
import org.example.sogone.auth.dto.PasswordRequestDTO;
import org.example.sogone.auth.dto.RefreshTokenRequestDTO;
import org.example.sogone.auth.dto.SignupRequestDTO;
import org.example.sogone.auth.dto.TokenPair;
import org.example.sogone.auth.service.AuthService;
import org.example.sogone.auth.service.EmailVerifyService;
import org.example.sogone.global.common.ApiResponse;
import org.example.sogone.security.jwt.RefreshTokenCookieManager;
import org.example.sogone.user.service.UserService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
	private final AuthService authService;
	private final RefreshTokenCookieManager cookieManager;
	private final AuthResponseFactory authResponseFactory;
	private final EmailVerifyService emailVerifyService;
	private final UserService userService;

	@PostMapping("/signup")
	public ResponseEntity<ApiResponse<AuthResponse>> signup(@RequestBody @Valid SignupRequestDTO request) {
		TokenPair tokens = authService.signup(request);

		return authResponseFactory.tokenResponse(HttpStatus.CREATED, tokens);
	}

	@PostMapping("/login")
	public ResponseEntity<ApiResponse<AuthResponse>> login(@RequestBody @Valid LoginRequestDTO request) {
		TokenPair tokens = authService.login(request);

		return authResponseFactory.tokenResponse(HttpStatus.OK, tokens);
	}

	@PostMapping("/reissue")
	public ResponseEntity<ApiResponse<AuthResponse>> reissue(
		@CookieValue(name = "${jwt.cookie.name}", required = false) String cookieRefreshToken,
		@RequestBody(required = false) RefreshTokenRequestDTO request
	) {
		String refreshToken =
			(cookieRefreshToken != null) ? cookieRefreshToken :
				(request != null) ? request.refreshToken() : null;

		TokenPair tokens = authService.reissue(refreshToken);

		return authResponseFactory.tokenResponse(HttpStatus.OK, tokens);
	}

	@PostMapping("/logout")
	public ResponseEntity<ApiResponse<Void>> logout(
		@CookieValue(name = "${jwt.cookie.name}", required = false) String cookieRefreshToken,
		@RequestBody(required = false) RefreshTokenRequestDTO request
	) {
		String refreshToken =
			(cookieRefreshToken != null) ? cookieRefreshToken :
				(request != null) ? request.refreshToken() : null;

		authService.logout(refreshToken);

		ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
		if (cookieRefreshToken != null) {
			builder.header(HttpHeaders.SET_COOKIE, cookieManager.delete().toString());
		}

		return builder.body(ApiResponse.ok(null));
	}

	@PostMapping("/email/send-code")
	public ResponseEntity<ApiResponse<Void>> emailSend(
		@RequestBody @Valid EmailSendRequestDTO request
	) {
		emailVerifyService.joinEmail(request);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@PostMapping("/email/verify")
	public ResponseEntity<ApiResponse<Void>> verifyEmailCode(
		@RequestBody @Valid EmailVerifyCodeRequestDTO request
	) {
		emailVerifyService.verifyEmailCode(request);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@PutMapping("/password/reset")
	public ResponseEntity<ApiResponse<Void>> resetController(
		@AuthenticationPrincipal Long userId,
		@RequestBody @Valid PasswordRequestDTO request
	) {
		authService.resetPassword(request, userId);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@PostMapping("/logout-all")
	public ResponseEntity<ApiResponse<Void>> logoutAllSession(
		@AuthenticationPrincipal Long userId
	) {
		authService.logoutAllSession(userId);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@GetMapping("/nickname")
	public ResponseEntity<ApiResponse<Void>> isUsedNickname(
		@RequestParam String nickname
	) {
		userService.isUsedNickname(nickname);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}
}
