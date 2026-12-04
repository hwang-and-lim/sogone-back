-- 좋아요 알림 묶기 ("민지님 외 3명이..."): 1시간 안에 같은 대상에 다시 생기면 행을 새로 만들지 않고 사람 수만 늘린다
ALTER TABLE notifications ADD COLUMN actor_count INT NOT NULL DEFAULT 1;
-- 묶을 알림 찾기 (받는 사람·종류·대상)
CREATE INDEX idx_notifications_group ON notifications (user_id, type, target_type, target_id, created_at DESC);
