-- outbox 처리 재시도: 다음 시도 시각(지수 백오프), 한도를 넘어 포기한 시각, 마지막 오류
ALTER TABLE outbox_events ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE outbox_events ADD COLUMN failed_at TIMESTAMPTZ NULL;
ALTER TABLE outbox_events ADD COLUMN last_error TEXT NULL;

DROP INDEX idx_outbox_unpublished;
CREATE INDEX idx_outbox_due ON outbox_events (next_attempt_at, id) WHERE published_at IS NULL AND failed_at IS NULL;
