package org.example.sogone.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

import lombok.Getter;

@Getter
public enum ErrorCode {
	// 400 Bad Request
	INVALID_INPUT(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
	CANNOT_REPORT_SELF(HttpStatus.BAD_REQUEST, "내 콘텐츠나 나 자신은 신고할 수 없습니다."),
	CHAINED_MERGE(HttpStatus.BAD_REQUEST, "다른 태그에 묶인 태그로는 묶을 수 없습니다 (묶기는 한 단계만)."),
	TOO_MANY_ARTISTS(HttpStatus.BAD_REQUEST, "장르별 활성 온보딩 아티스트는 최대 12명입니다."),
	CANNOT_CHANGE_OWN_ROLE(HttpStatus.BAD_REQUEST, "내 권한은 바꿀 수 없습니다."),
	NOT_RESTRICTED(HttpStatus.BAD_REQUEST, "이용 제한 중인 사용자가 아닙니다."),
	UNSUPPORTED_PROVIDER(HttpStatus.BAD_REQUEST, "지원하지 않는 로그인 플랫폼입니다."),
	NO_MATCH_CODE(HttpStatus.BAD_REQUEST, "인증코드가 일치하지 않습니다."),
	INVALID_EMAIL(HttpStatus.BAD_REQUEST, "이메일 형식이 올바르지 않습니다."),
	NOT_VERIFY_EMAIL(HttpStatus.BAD_REQUEST, "인증되지 않은 이메일입니다."),
	NO_MATCH_PASSWORD(HttpStatus.BAD_REQUEST, "비밀번호가 일치하지 않습니다."),
	NO_PASSWORD(HttpStatus.BAD_REQUEST, "비밀번호로 가입한 계정이 아닙니다."),
	INVALID_IMAGE(HttpStatus.BAD_REQUEST, "JPG나 PNG 이미지만 올릴 수 있습니다."),
	INVALID_TAG(HttpStatus.BAD_REQUEST, "사용할 수 없는 태그입니다."),
	CANNOT_FOLLOW_SELF(HttpStatus.BAD_REQUEST, "자기 자신은 팔로우할 수 없습니다."),
	CANNOT_BLOCK_SELF(HttpStatus.BAD_REQUEST, "자기 자신은 차단할 수 없습니다."),
	GENRE_REQUIRED(HttpStatus.BAD_REQUEST, "장르를 골라 주세요."),
	INVALID_PARENT(HttpStatus.BAD_REQUEST, "대댓글에는 답글을 달 수 없습니다."),
	COLLECTION_LIMIT(HttpStatus.BAD_REQUEST, "컬렉션은 100개까지 만들 수 있습니다."),
	COLLECTION_FULL(HttpStatus.BAD_REQUEST, "컬렉션에는 200곡까지 담을 수 있습니다."),
	ORDER_MISMATCH(HttpStatus.BAD_REQUEST, "보낸 곡 목록이 컬렉션의 곡과 다릅니다."),

	// 401 Unauthorized
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다."),
	TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Access Token 이 만료되었습니다."),
	INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 토큰입니다."),
	INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 Refresh Token 입니다."),
	INVALID_SOCIAL_TOKEN(HttpStatus.UNAUTHORIZED, "소셜 로그인 인증에 실패했습니다."),

	// 403 Forbidden
	FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
	SAME_ADMIN(HttpStatus.FORBIDDEN, "제재를 요청한 운영자는 승인할 수 없습니다."),
	USER_RESTRICTED(HttpStatus.FORBIDDEN, "제한된 계정입니다."),
	REVIEW_REMOVED(HttpStatus.FORBIDDEN, "운영자가 지운 리뷰는 다시 쓸 수 없습니다."),
	BLOCKED_USER(HttpStatus.FORBIDDEN, "차단 관계인 사용자입니다."),

	// 404 Not Found
	NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 리소스를 찾을 수 없습니다."),
	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."),
	TRACK_NOT_FOUND(HttpStatus.NOT_FOUND, "곡을 찾을 수 없습니다."),
	ALBUM_NOT_FOUND(HttpStatus.NOT_FOUND, "앨범을 찾을 수 없습니다."),
	ARTIST_NOT_FOUND(HttpStatus.NOT_FOUND, "아티스트를 찾을 수 없습니다."),
	POST_NOT_FOUND(HttpStatus.NOT_FOUND, "게시글을 찾을 수 없습니다."),
	COMMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "댓글을 찾을 수 없습니다."),
	COLLECTION_NOT_FOUND(HttpStatus.NOT_FOUND, "컬렉션을 찾을 수 없습니다."),
	NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "알림을 찾을 수 없습니다."),
	IMPRESSION_NOT_FOUND(HttpStatus.NOT_FOUND, "추천 기록을 찾을 수 없습니다."),
	REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "신고를 찾을 수 없습니다."),
	SANCTION_NOT_FOUND(HttpStatus.NOT_FOUND, "제재 기록을 찾을 수 없습니다."),
	GENRE_NOT_FOUND(HttpStatus.NOT_FOUND, "장르를 찾을 수 없습니다."),
	TAG_NOT_FOUND(HttpStatus.NOT_FOUND, "태그를 찾을 수 없습니다."),
	RATING_NOT_FOUND(HttpStatus.NOT_FOUND, "평가를 찾을 수 없습니다."),
	REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "리뷰를 찾을 수 없습니다."),

	// 405 Not Allowed
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 HTTP 메서드입니다."),

	// 409 Conflict
	DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "이미 존재하는 닉네임입니다."),
	ALREADY_ONBOARDED(HttpStatus.CONFLICT, "이미 온보딩을 마쳤습니다."),
	NOT_ONBOARDED(HttpStatus.CONFLICT, "온보딩을 먼저 마쳐 주세요."),
	ALREADY_REPORTED(HttpStatus.CONFLICT, "이미 신고했습니다."),
	ALREADY_HANDLED(HttpStatus.CONFLICT, "이미 처리된 요청입니다."),
	ALREADY_IN_COLLECTION(HttpStatus.CONFLICT, "이미 컬렉션에 담긴 곡입니다."),
	DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 존재하는 이메일입니다."),
	DATA_CONFLICT(HttpStatus.CONFLICT, "요청이 충돌되었습니다."),

	// 413
	FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "파일이 너무 큽니다. 10MB까지 올릴 수 있습니다."),

	// 415
	UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 Content-Type입니다."),

	// 423 Locked
	ACCOUNT_LOCKED(HttpStatus.UNAUTHORIZED, "비밀번호를 여러 번 틀렸습니다. 잠시 후 다시 시도해주세요."),

	// 429 Too Many Requests
	TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도해주세요."),
	TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "인증 요청이 너무 많습니다. 잠시 다시 시도해주세요."),

	// 500
	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다."),

	// 503 Service Unavailable
	EXTERNAL_API_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "외부 서비스에 연결할 수 없습니다. 잠시 후 다시 시도해주세요.");

	private final HttpStatus status;
	private final String message;

	ErrorCode(HttpStatus status, String message) {
		this.status = status;
		this.message = message;
	}

	public static ErrorCode toErrorCode(HttpStatusCode statusCode) {
		return switch (statusCode.value()) {
			case 400 -> ErrorCode.INVALID_INPUT;
			case 401 -> ErrorCode.UNAUTHORIZED;
			case 403 -> ErrorCode.FORBIDDEN;
			case 404 -> ErrorCode.NOT_FOUND;
			case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
			case 413 -> ErrorCode.FILE_TOO_LARGE;
			case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
			case 429 -> ErrorCode.TOO_MANY_REQUESTS;
			default -> ErrorCode.INTERNAL_SERVER_ERROR;
		};
	}
}
