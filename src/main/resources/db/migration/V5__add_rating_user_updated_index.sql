-- 내 평가 목록·남의 평가 목록 (API 문서 6-7, 4-3): 사용자별 최신순
CREATE INDEX idx_track_ratings_user_updated ON track_ratings (user_id, updated_at DESC);
CREATE INDEX idx_album_ratings_user_updated ON album_ratings (user_id, updated_at DESC);
