-- =========================================================
-- V6: 공식 태그 시드 (리뷰 쓰기 추천 칩·장르 상세 인기 태그에 쓰인다)
--  category: MOOD(분위기) · SITUATION(상황) · SEASON(계절·날씨)
--  이름 규칙: 앞뒤 공백 없음, 영문 소문자, 공백 하나 (API 문서 7-2와 같은 정리 규칙)
-- =========================================================
INSERT INTO tags (name, is_official, category)
VALUES ('새벽감성', true, 'MOOD'),
       ('잔잔한', true, 'MOOD'),
       ('신나는', true, 'MOOD'),
       ('몽환적인', true, 'MOOD'),
       ('쓸쓸한', true, 'MOOD'),
       ('설레는', true, 'MOOD'),
       ('따뜻한', true, 'MOOD'),
       ('청량한', true, 'MOOD'),
       ('그루비한', true, 'MOOD'),
       ('위로가 되는', true, 'MOOD'),
       ('드라이브', true, 'SITUATION'),
       ('운동', true, 'SITUATION'),
       ('공부할 때', true, 'SITUATION'),
       ('출근길', true, 'SITUATION'),
       ('퇴근길', true, 'SITUATION'),
       ('잠들기 전', true, 'SITUATION'),
       ('카페', true, 'SITUATION'),
       ('산책', true, 'SITUATION'),
       ('여행', true, 'SITUATION'),
       ('비 오는 날', true, 'SEASON'),
       ('여름밤', true, 'SEASON'),
       ('겨울', true, 'SEASON'),
       ('봄', true, 'SEASON'),
       ('가을', true, 'SEASON')
ON CONFLICT (name) DO NOTHING;
