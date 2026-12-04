package org.example.sogone.admin.dashboard;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.example.sogone.admin.dashboard.DashboardDtos.AppleApiDaily;
import org.example.sogone.admin.dashboard.DashboardDtos.AppleApiToday;
import org.example.sogone.admin.dashboard.DashboardDtos.Counts;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class DashboardRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public Counts counts(long tagCandidates) {
		return jdbc.queryForObject("""
				SELECT (SELECT count(*) FROM (SELECT DISTINCT target_type, target_id FROM reports
				                              WHERE status IN ('PENDING', 'BLINDED')) r) AS reports,
				       (SELECT count(DISTINCT track_id) FROM track_error_reports WHERE status = 'PENDING') AS track_errors,
				       (SELECT count(*) FROM users WHERE status = 'RESTRICTED') AS restricted,
				       (SELECT count(*) FROM user_sanctions WHERE action = 'PERMANENT' AND approved_by IS NULL) AS permanent
				""", Map.of(), (rs, n) -> new Counts(rs.getLong("reports"), tagCandidates, rs.getLong("track_errors"),
			rs.getLong("restricted"), rs.getLong("permanent")));
	}

	/** 대기열 원본: 오래 기다린 순 */
	public record QueueRow(String kind, String targetType, Long targetId, String label, int count, String topReason,
						   java.time.Instant waitingSince) {
	}

	public List<QueueRow> findQueue(int limit) {
		return jdbc.query("""
				SELECT * FROM (
				    SELECT 'REPORT' AS kind, target_type, target_id, NULL AS label, count(*) AS c,
				           mode() WITHIN GROUP (ORDER BY reason) AS top_reason, min(created_at) AS since
				    FROM reports WHERE status IN ('PENDING', 'BLINDED') GROUP BY target_type, target_id
				    UNION ALL
				    SELECT 'TRACK_ERROR', NULL, e.track_id, min(t.title), count(*),
				           mode() WITHIN GROUP (ORDER BY e.error_type), min(e.created_at)
				    FROM track_error_reports e JOIN tracks t ON t.id = e.track_id
				    WHERE e.status = 'PENDING' GROUP BY e.track_id) q
				ORDER BY since, kind, target_id LIMIT :limit
				""", Map.of("limit", limit),
			(rs, n) -> new QueueRow(rs.getString("kind"), rs.getString("target_type"), rs.getLong("target_id"),
				rs.getString("label"), rs.getInt("c"), rs.getString("top_reason"),
				rs.getTimestamp("since").toInstant()));
	}

	public AppleApiToday appleApi(LocalDate date) {
		return jdbc.queryForObject("""
				SELECT COALESCE(sum(call_count), 0) AS calls, COALESCE(sum(cache_hit_count), 0) AS hits,
				       COALESCE(sum(error_429_count), 0) AS e429, COALESCE(sum(circuit_open_count), 0) AS circuit
				FROM apple_api_daily_stats WHERE stat_date = :date
				""", Map.of("date", Date.valueOf(date)), (rs, n) -> {
			long calls = rs.getLong("calls");
			long hits = rs.getLong("hits");
			double rate = calls + hits == 0 ? 0 : Math.round(hits * 1000.0 / (calls + hits)) / 1000.0;
			return new AppleApiToday(calls, rate, rs.getLong("e429"), rs.getLong("circuit"));
		});
	}

	public List<AppleApiDaily> appleApiDaily(LocalDate from, LocalDate to) {
		return jdbc.query("""
				SELECT * FROM apple_api_daily_stats WHERE stat_date BETWEEN :from AND :to ORDER BY stat_date DESC, purpose
				""", Map.of("from", Date.valueOf(from), "to", Date.valueOf(to)),
			(rs, n) -> new AppleApiDaily(rs.getDate("stat_date").toLocalDate(), rs.getString("purpose"),
				rs.getInt("call_count"), rs.getInt("cache_hit_count"), rs.getInt("error_429_count"),
				rs.getInt("error_other_count"), rs.getInt("circuit_open_count"), rs.getInt("avg_latency_ms")));
	}
}
