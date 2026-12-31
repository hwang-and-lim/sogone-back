-- =========================================================
-- V14: 글 없이 태그만 단 곡 평가도 리뷰로 센다
--  - 이미 저장된 "태그만 있는 평가"를 곡·사용자 리뷰 수에 더한다 (글이 있는 평가는 이미 세어져 있다)
-- =========================================================
CREATE TEMPORARY TABLE tag_only_ratings ON COMMIT DROP AS
SELECT r.track_id, r.user_id
FROM track_ratings r
WHERE COALESCE(r.review, '') = ''
  AND EXISTS (SELECT 1 FROM track_tags tt WHERE tt.user_id = r.user_id AND tt.track_id = r.track_id);

UPDATE track_stats s
SET review_count = s.review_count + t.cnt,
    updated_at   = now()
FROM (SELECT track_id, count(*) AS cnt FROM tag_only_ratings GROUP BY track_id) t
WHERE s.track_id = t.track_id;

UPDATE user_stats s
SET review_count = s.review_count + t.cnt,
    updated_at   = now()
FROM (SELECT user_id, count(*) AS cnt FROM tag_only_ratings GROUP BY user_id) t
WHERE s.user_id = t.user_id;
