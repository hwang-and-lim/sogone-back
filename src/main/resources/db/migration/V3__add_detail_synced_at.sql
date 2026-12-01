-- =========================================================
-- V3: 상세 동기화 시각
--  곡 상세 조회로 함께 저장된 앨범·아티스트는 정보가 일부뿐이다
--  (앨범: 수록곡 1개 / 아티스트: 이미지·앨범 목록 없음).
--  앨범·아티스트 상세로 저장했을 때만 이 값을 채우고,
--  상세 조회는 이 값이 있을 때만 DB에서 응답한다 (NULL이면 Apple에서 보충).
-- =========================================================
ALTER TABLE albums
    ADD COLUMN detail_synced_at TIMESTAMPTZ NULL;

ALTER TABLE artists
    ADD COLUMN detail_synced_at TIMESTAMPTZ NULL;
