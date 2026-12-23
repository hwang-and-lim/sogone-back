package org.example.sogone.admin.audit;

import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.example.sogone.global.common.PageResponse;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 운영자 작업 기록 (admin_audit_logs).
 * 상태를 바꾸는 운영자 API는 같은 트랜잭션 안에서 record를 부른다 (작업이 롤백되면 기록도 남지 않음)
 */
@Component
@RequiredArgsConstructor
public class AuditLogger {
	private final NamedParameterJdbcTemplate jdbc;
	private final ObjectMapper objectMapper;

	/** before·after는 Map 등 JSON으로 바꿀 수 있는 값 (null 가능) */
	public void record(Long adminId, AuditAction action, String targetType, Long targetId, Object before,
		Object after, String memo) {
		jdbc.update("""
				INSERT INTO admin_audit_logs (admin_id, action, target_type, target_id, before_value, after_value, memo)
				VALUES (:adminId, :action, :targetType, :targetId, CAST(:before AS jsonb), CAST(:after AS jsonb), :memo)
				""", new MapSqlParameterSource("adminId", adminId).addValue("action", action.name())
			.addValue("targetType", targetType).addValue("targetId", targetId, Types.BIGINT)
			.addValue("before", json(before), Types.VARCHAR).addValue("after", json(after), Types.VARCHAR)
			.addValue("memo", truncate(memo), Types.VARCHAR));
	}

	/** 최신순. 조건은 모두 선택 */
	public PageResponse<AuditLogItem> find(Long adminId, String targetType, Long targetId, int page, int size) {
		StringBuilder where = new StringBuilder("WHERE TRUE ");
		MapSqlParameterSource params = new MapSqlParameterSource();
		if (adminId != null) {
			where.append("AND l.admin_id = :adminId ");
			params.addValue("adminId", adminId);
		}
		if (targetType != null) {
			where.append("AND l.target_type = :targetType ");
			params.addValue("targetType", targetType);
		}
		if (targetId != null) {
			where.append("AND l.target_id = :targetId ");
			params.addValue("targetId", targetId);
		}
		List<AuditLogItem> items = new ArrayList<>(jdbc.query("""
				SELECT l.id, l.admin_id, u.nickname, l.action, l.target_type, l.target_id,
				       l.before_value::text AS before_value, l.after_value::text AS after_value, l.memo, l.created_at
				FROM admin_audit_logs l JOIN users u ON u.id = l.admin_id
				""" + where + "ORDER BY l.created_at DESC, l.id DESC LIMIT :size OFFSET :offset",
			params.addValue("size", size).addValue("offset", (long)page * size),
			(rs, n) -> new AuditLogItem(rs.getLong("id"),
				new AuditLogItem.Admin(rs.getLong("admin_id"), rs.getString("nickname")),
				rs.getString("action"), rs.getString("target_type"), (Long)rs.getObject("target_id"),
				tree(rs.getString("before_value")), tree(rs.getString("after_value")), rs.getString("memo"),
				rs.getTimestamp("created_at").toInstant())));
		Long total = jdbc.queryForObject("SELECT count(*) FROM admin_audit_logs l " + where, params, Long.class);
		return PageResponse.of(items, page, size, total == null ? 0 : total);
	}

	private String json(Object value) {
		return value == null ? null : objectMapper.writeValueAsString(value);
	}

	private tools.jackson.databind.JsonNode tree(String json) {
		return json == null ? null : objectMapper.readTree(json);
	}

	private static String truncate(String memo) {
		return memo == null || memo.length() <= 500 ? memo : memo.substring(0, 500);
	}

	/** null 값도 넣을 수 있는 Map (Map.of는 null 불가) */
	public static Map<String, Object> values(Object... keyValues) {
		Map<String, Object> map = new java.util.LinkedHashMap<>();
		for (int i = 0; i < keyValues.length; i += 2) {
			map.put((String)keyValues[i], keyValues[i + 1]);
		}
		return map;
	}
}
