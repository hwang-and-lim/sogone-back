-- =========================================================
-- V12: users.role 값을 애플리케이션(Role enum)과 같은 USER·ADMIN으로 통일
--  ROLE_ADMIN처럼 접두사가 붙은 값은 읽을 수 없어 로그인이 실패했다
-- =========================================================
UPDATE users
SET role = substring(role FROM 6)
WHERE role LIKE 'ROLE\_%';

ALTER TABLE users
    ALTER COLUMN role SET DEFAULT 'USER',
    ADD CONSTRAINT chk_users_role CHECK (role IN ('USER', 'ADMIN'));
