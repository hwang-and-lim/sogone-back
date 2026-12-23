-- 곡 리뷰 좋아요 수 (앨범 평가에는 V1부터 있음). review_likes를 매번 세지 않고 이 값을 +1/-1 한다 (API 문서 6-6)
ALTER TABLE track_ratings
    ADD COLUMN like_count INT NOT NULL DEFAULT 0;
