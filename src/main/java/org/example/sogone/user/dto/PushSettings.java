package org.example.sogone.user.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 알림 설정 (users.push_* 컬럼 4개). enabled가 false면 나머지와 관계없이 푸시를 보내지 않는다
 */
public record PushSettings(
	@NotNull Boolean enabled,
	@NotNull Boolean like,
	@NotNull Boolean comment,
	@NotNull Boolean follow
) {
}
