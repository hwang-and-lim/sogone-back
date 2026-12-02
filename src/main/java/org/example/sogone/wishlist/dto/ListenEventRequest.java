package org.example.sogone.wishlist.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 듣기 기록 (API 문서 15장).
 *
 * @param service OUTBOUND_CLICK일 때 필수
 */
public record ListenEventRequest(
	@NotBlank String appleId,
	@NotNull EventType eventType,
	Service service,
	Screen screen
) {
	public enum EventType {
		PREVIEW_PLAY,     // 미리듣기 재생
		OUTBOUND_CLICK    // 바로가기 클릭
	}

	public enum Service {
		YOUTUBE_MUSIC, MELON, APPLE_MUSIC, SPOTIFY
	}

	public enum Screen {
		TRACK, ALBUM, HOME, ONBOARDING, COMMUNITY, WISHLIST
	}
}
