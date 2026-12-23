-- 곡 상세의 "이 곡이 추천된 글" (GET /api/tracks/{appleId}/posts) 조회용
CREATE INDEX idx_post_tracks_track_id ON post_tracks (track_id) WHERE track_id IS NOT NULL;
