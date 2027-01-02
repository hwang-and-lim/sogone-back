-- 가수의 목소리가 없는 반주 버전인지 (제목의 괄호 안 표시로 계산, 추천·검색에서 거른다)
-- 규칙은 InstrumentalTitles.java와 같아야 한다 (InstrumentalTitlesTest가 확인)
ALTER TABLE tracks
    ADD COLUMN instrumental BOOLEAN NOT NULL GENERATED ALWAYS AS (
        title ~* '[(\[][^)\]]*(?<![a-z])(inst|instrumental|karaoke|off[ -]?vocal|mr(?=\s*([)\]]|ver)))(?![a-z])'
        ) STORED;
