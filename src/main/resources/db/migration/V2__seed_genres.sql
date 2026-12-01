-- =========================================================
-- V2: 장르 시드 데이터
--  1) genres          : 소곤에서 쓰는 장르 (화면·필터 기준)
--  2) genre_apple_map : Apple 장르 id → 소곤 장르 매핑
-- 매핑되지 않는 Apple 장르는 upsert 서비스에서 'etc'(기타)로 보낸다
-- =========================================================

-- 1) 소곤 장르
--  - id는 직접 넣지 않는다. IDENTITY 시퀀스가 진행되지 않아 나중에 INSERT할 때 PK 충돌이 나기 때문
--  - 다른 곳에서 참조할 때는 id 대신 slug(UNIQUE)로 찾는다
--  - parent_id는 일단 NULL(평면 구조). 하위 장르가 필요해지면 V3에서 추가
INSERT INTO genres (name, slug, sort_order)
VALUES ('K-Pop', 'k-pop', 1),
       ('팝', 'pop', 2),
       ('힙합/랩', 'hip-hop', 3),
       ('R&B/소울', 'rnb-soul', 4),
       ('록', 'rock', 5),
       ('얼터너티브/인디', 'alternative', 6),
       ('일렉트로닉/댄스', 'electronic', 7),
       ('싱어송라이터', 'singer-songwriter', 8),
       ('J-Pop', 'j-pop', 9),
       ('재즈', 'jazz', 10),
       ('클래식', 'classical', 11),
       ('OST', 'soundtrack', 12),
       ('컨트리/포크', 'country-folk', 13),
       ('기타', 'etc', 99);
-- 매핑 실패 시 기본값 (primary_genre_id NOT NULL 대비)

-- 2) Apple 장르 → 소곤 장르 매핑
--  - VALUES로 (Apple id, Apple 이름, 소곤 slug) 표를 만들고 genres와 slug로 조인해 genre_id를 채운다
--    → 소곤 genre id를 SQL에 하드코딩하지 않아도 된다
--  - Apple '34'(Music)는 모든 곡에 붙는 최상위 장르라 매핑하지 않는다 (클라이언트에서도 걸러냄)
--  - 여러 Apple 장르를 하나의 소곤 장르로 묶을 수 있다 (예: Electronic, Dance → electronic)
INSERT INTO genre_apple_map (apple_genre_id, apple_genre_name, genre_id)
SELECT m.apple_genre_id, m.apple_genre_name, g.id
FROM (VALUES ('51', 'K-Pop', 'k-pop'),
             ('14', '팝', 'pop'),
             ('18', '힙합/랩', 'hip-hop'),
             ('15', 'R&B/소울', 'rnb-soul'),
             ('21', '록', 'rock'),
             ('1153', '메탈', 'rock'),   -- 록의 하위 장르
             ('20', '얼터너티브', 'alternative'),
             ('7', '일렉트로닉', 'electronic'),
             ('17', '댄스', 'electronic'),
             ('10', '싱어송라이터', 'singer-songwriter'),
             ('27', 'J-Pop', 'j-pop'), -- 목록엔 없음. 실제 곡에서 확인 후 유지/삭제
             ('11', '재즈', 'jazz'),
             ('5', '클래식', 'classical'),
             ('16', 'OST', 'soundtrack'),
             ('6', '컨트리', 'country-folk'),
             ('2', '블루스', 'etc'),
             ('24', '레게', 'etc'),
             ('12', '라틴', 'etc'),
             ('19', '월드 뮤직', 'etc'),
             ('4', '어린이 음악', 'etc'),
             ('22', '크리스천', 'etc'),
             ('8', '홀리데이', 'etc'))
         AS m(apple_genre_id, apple_genre_name, slug)
         JOIN genres g ON g.slug = m.slug;
-- '34'(음악)은 모든 장르의 최상위라 매핑하지 않는다