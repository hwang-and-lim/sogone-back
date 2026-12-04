package org.example.sogone.admin.trackerror;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.example.sogone.admin.trackerror.TrackErrorDtos.TrackErrorGroup;
import org.example.sogone.admin.trackerror.TrackErrorDtos.TrackRef;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
public class AdminTrackErrorRepository {
	public static final List<String> OPEN = List.of("PENDING");
	public static final List<String> DONE = List.of("FIXED", "REJECTED");
	private static final TypeReference<Map<String, Integer>> COUNTS = new TypeReference<>() {
	};

	private final NamedParameterJdbcTemplate jdbc;
	private final ObjectMapper objectMapper;

	/** 곡별로 묶음. 처리 전은 오래 기다린 순, 처리 끝은 최근 처리 순 */
	public List<TrackErrorGroup> findGroups(List<String> statuses, int size, long offset) {
		String order = statuses.equals(OPEN) ? "first_at, track_id" : "last_handled DESC, track_id DESC";
		return jdbc.query("""
				SELECT g.track_id, g.c, g.first_at, t.apple_id, t.title, t.artist_display_name,
				       (SELECT jsonb_object_agg(error_type, n) FROM (
				            SELECT error_type, count(*) AS n FROM track_error_reports
				            WHERE track_id = g.track_id AND status IN (:statuses) GROUP BY 1) x) AS error_types,
				       (SELECT jsonb_object_agg(service, n) FROM (
				            SELECT service, count(*) AS n FROM track_error_reports
				            WHERE track_id = g.track_id AND status IN (:statuses) AND service IS NOT NULL GROUP BY 1) x)
				           AS services,
				       (SELECT string_agg(memo, E'\\x1f' ORDER BY id DESC) FROM (
				            SELECT id, memo FROM track_error_reports
				            WHERE track_id = g.track_id AND status IN (:statuses) AND memo IS NOT NULL
				            ORDER BY id DESC LIMIT 10) x) AS memos
				FROM (SELECT track_id, count(*) AS c, min(created_at) AS first_at, max(handled_at) AS last_handled
				      FROM track_error_reports WHERE status IN (:statuses) GROUP BY track_id) g
				JOIN tracks t ON t.id = g.track_id
				ORDER BY\s""" + order + " LIMIT :size OFFSET :offset",
			Map.of("statuses", statuses, "size", size, "offset", offset),
			(rs, n) -> new TrackErrorGroup(
				new TrackRef(rs.getLong("track_id"), rs.getString("apple_id"), rs.getString("title"),
					rs.getString("artist_display_name")),
				rs.getInt("c"), counts(rs.getString("error_types")), counts(rs.getString("services")),
				rs.getString("memos") == null ? List.of() : Arrays.asList(rs.getString("memos").split("\u001f")),
				rs.getTimestamp("first_at").toInstant()));
	}

	public long countGroups(List<String> statuses) {
		Long count = jdbc.queryForObject(
			"SELECT count(DISTINCT track_id) FROM track_error_reports WHERE status IN (:statuses)",
			Map.of("statuses", statuses), Long.class);
		return count == null ? 0 : count;
	}

	public record TrackInfo(String appleId, String title) {
	}

	public Optional<TrackInfo> findTrack(Long trackId) {
		return jdbc.query("SELECT apple_id, title FROM tracks WHERE id = :id", Map.of("id", trackId),
			(rs, n) -> new TrackInfo(rs.getString("apple_id"), rs.getString("title"))).stream().findFirst();
	}

	/** 처리 전 신고를 잠그고 신고자 id들 (중복 포함) */
	public List<Long> lockPendingReporters(Long trackId) {
		return jdbc.queryForList("""
				SELECT user_id FROM track_error_reports WHERE track_id = :trackId AND status = 'PENDING' FOR UPDATE
				""", Map.of("trackId", trackId), Long.class);
	}

	public int closePending(Long trackId, String status, Long adminId) {
		return jdbc.update("""
				UPDATE track_error_reports SET status = :status, handled_by = :adminId, handled_at = now()
				WHERE track_id = :trackId AND status = 'PENDING'
				""", Map.of("trackId", trackId, "status", status, "adminId", adminId));
	}

	private Map<String, Integer> counts(String json) {
		return json == null ? Map.of() : objectMapper.readValue(json, COUNTS);
	}
}
