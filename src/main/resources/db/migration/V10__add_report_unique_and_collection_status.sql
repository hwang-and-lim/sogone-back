-- 같은 사람이 같은 대상을 한 번만 신고 (API 문서 14-1)
ALTER TABLE reports ADD CONSTRAINT uq_reports_reporter_target UNIQUE (reporter_id, target_type, target_id);

-- 컬렉션도 신고 3건이면 자동 블라인드 (NORMAL / BLINDED)
ALTER TABLE collections ADD COLUMN status TEXT NOT NULL DEFAULT 'NORMAL';
