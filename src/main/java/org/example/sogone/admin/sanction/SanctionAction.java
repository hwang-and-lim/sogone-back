package org.example.sogone.admin.sanction;

/**
 * 제재 종류. WARNING·CONTENT_REMOVED는 기록과 알림만, RESTRICTED는 1·7·30일,
 * PERMANENT는 다른 운영자의 2차 승인 후 적용, LIFTED는 해제 기록
 */
public enum SanctionAction {
	WARNING, CONTENT_REMOVED, RESTRICTED, PERMANENT, LIFTED
}
