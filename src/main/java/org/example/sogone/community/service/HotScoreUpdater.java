package org.example.sogone.community.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 글 인기 점수(posts.hot_score) 주기 계산.
 * <pre>
 * hot_score = (1 + 좋아요×1 + 댓글×2 + 담긴 수×3) / (작성 후 시간 + 2)^1.5
 * </pre>
 * - 담기(실제로 들어보려는 행동) > 댓글(대화) > 좋아요 순으로 무게를 둔다
 * - 시간 감쇠는 Hacker News식: 오래된 글일수록 같은 반응이라도 점수가 낮다. +2는 막 쓴 글이 과하게 뜨지 않게 하는 값
 * - 기본 1점은 반응이 없는 글끼리 최신 글이 앞에 오게 한다
 * HOT 정렬은 최대 한 달(MONTH)까지만 보므로 그보다 오래된 글은 다시 계산하지 않는다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HotScoreUpdater {
	static final double LIKE_WEIGHT = 1;
	static final double COMMENT_WEIGHT = 2;
	static final double WISHLIST_WEIGHT = 3;
	static final double GRAVITY = 1.5;

	private final JdbcTemplate jdbcTemplate;

	@Scheduled(fixedDelayString = "${community.hot-score.interval:PT10M}",
		initialDelayString = "${community.hot-score.interval:PT10M}")
	public int refresh() {
		int updated = jdbcTemplate.update("""
				UPDATE posts SET hot_score =
					(1 + like_count * ? + comment_count * ? + wishlist_count * ?)
					/ power(EXTRACT(EPOCH FROM (now() - created_at)) / 3600 + 2, ?)
				WHERE deleted_at IS NULL AND status = 'NORMAL' AND created_at >= now() - interval '32 days'
				""", LIKE_WEIGHT, COMMENT_WEIGHT, WISHLIST_WEIGHT, GRAVITY);
		log.debug("hot_score 갱신: {}개", updated);
		return updated;
	}
}
