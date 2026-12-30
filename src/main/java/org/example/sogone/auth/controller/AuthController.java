package org.example.sogone.auth.controller;

import org.example.sogone.auth.component.AuthResponseFactory;
import org.example.sogone.auth.dto.AuthResponse;
import org.example.sogone.auth.dto.EmailSendRequestDTO;
import org.example.sogone.auth.dto.EmailVerifyCodeRequestDTO;
import org.example.sogone.auth.dto.LoginRequestDTO;
import org.example.sogone.auth.dto.PasswordForgotConfirmRequestDTO;
import org.example.sogone.auth.dto.PasswordRequestDTO;
import org.example.sogone.auth.dto.RefreshTokenRequestDTO;
import org.example.sogone.auth.dto.SignupRequestDTO;
import org.example.sogone.auth.dto.TokenPair;
import org.example.sogone.auth.service.AuthService;
import org.example.sogone.auth.service.EmailVerifyService;
import org.example.sogone.auth.service.PasswordForgotService;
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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "1. 인증")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
	private final AuthService authService;
	private final RefreshTokenCookieManager cookieManager;
	private final AuthResponseFactory authResponseFactory;
	private final EmailVerifyService emailVerifyService;
	private final PasswordForgotService passwordForgotService;
	private final UserService userService;

	@Operation(summary = "이메일 가입")
	@PostMapping("/signup")
	public ResponseEntity<ApiResponse<AuthResponse>> signup(@RequestBody @Valid SignupRequestDTO request) {
		TokenPair tokens = authService.signup(request);

		return authResponseFactory.tokenResponse(HttpStatus.CREATED, tokens);
	}

	@Operation(summary = "이메일 로그인")
	@PostMapping("/login")
	public ResponseEntity<ApiResponse<AuthResponse>> login(@RequestBody @Valid LoginRequestDTO request) {
		TokenPair tokens = authService.login(request);

		return authResponseFactory.tokenResponse(HttpStatus.OK, tokens);
	}

	@Operation(summary = "토큰 재발급")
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

	@Operation(summary = "로그아웃 (이 기기)")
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

	@Operation(summary = "이메일 인증 코드 보내기")
	@PostMapping("/email/send-code")
	public ResponseEntity<ApiResponse<Void>> emailSend(
		@RequestBody @Valid EmailSendRequestDTO request
	) {
		emailVerifyService.joinEmail(request);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@Operation(summary = "인증 코드 확인")
	@PostMapping("/email/verify")
	public ResponseEntity<ApiResponse<Void>> verifyEmailCode(
		@RequestBody @Valid EmailVerifyCodeRequestDTO request
	) {
		emailVerifyService.verifyEmailCode(request);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@Operation(summary = "비밀번호 찾기: 재설정 코드 보내기")
	@PostMapping("/password/forgot")
	public ResponseEntity<ApiResponse<Void>> forgotPassword(@RequestBody @Valid EmailSendRequestDTO request) {
		passwordForgotService.sendCode(request);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@Operation(summary = "비밀번호 찾기: 코드 확인 후 새 비밀번호로 변경")
	@PostMapping("/password/forgot/confirm")
	public ResponseEntity<ApiResponse<Void>> confirmForgotPassword(
		@RequestBody @Valid PasswordForgotConfirmRequestDTO request
	) {
		passwordForgotService.confirm(request);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@Operation(summary = "비밀번호 변경 (PUT /api/me/password와 같음)")
	@PutMapping("/password/reset")
	public ResponseEntity<ApiResponse<Void>> resetController(
		@AuthenticationPrincipal Long userId,
		@RequestBody @Valid PasswordRequestDTO request
	) {
		authService.resetPassword(request, userId);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@Operation(summary = "모든 기기에서 로그아웃")
	@PostMapping("/logout-all")
	public ResponseEntity<ApiResponse<Void>> logoutAllSession(
		@AuthenticationPrincipal Long userId
	) {
		authService.logoutAllSession(userId);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}

	@Operation(summary = "닉네임 중복 확인")
	@GetMapping("/nickname")
	public ResponseEntity<ApiResponse<Void>> isUsedNickname(
		@RequestParam String nickname
	) {
		userService.isUsedNickname(nickname);

		return ResponseEntity.ok().body(ApiResponse.ok(null));
	}
}
