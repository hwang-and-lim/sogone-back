package org.example.sogone.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PasswordForgotConfirmRequestDTO(
	@NotNull String email,
	@NotBlank String code,
	@NotBlank @Size(min = 8, max = 64, message = "비밀번호는 8~64자여야 합니다.") String newPassword
) {
}
