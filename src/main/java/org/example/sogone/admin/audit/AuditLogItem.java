package org.example.sogone.admin.audit;

import java.time.Instant;

import tools.jackson.databind.JsonNode;

public record AuditLogItem(
	Long id,
	Admin admin,
	String action,
	String targetType,
	Long targetId,
	JsonNode beforeValue,
	JsonNode afterValue,
	String memo,
	Instant createdAt
) {
	public record Admin(Long userId, String nickname) {
	}
}
