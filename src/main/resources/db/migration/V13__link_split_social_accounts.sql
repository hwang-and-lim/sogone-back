-- =========================================================
-- V13: 같은 이메일인데 소셜 로그인 때 따로 만들어진 계정을 이메일 가입(LOCAL) 계정에 연결
--  - 온보딩을 하지 않았고, 모든 로그인 수단이 그 이메일로 인증된 소셜 계정만 옮긴다
--  - 비게 된 계정은 탈퇴 상태로 바꾸고 세션을 지운다 (다시 로그인하면 기존 계정으로 들어간다)
-- =========================================================
CREATE TEMPORARY TABLE split_accounts ON COMMIT DROP AS
SELECT DISTINCT s.id AS social_user_id, t.id AS local_user_id
FROM users s
         JOIN user_auth_providers sp ON sp.user_id = s.id AND sp.provider <> 'LOCAL'
         JOIN user_auth_providers lp ON lp.provider = 'LOCAL' AND lp.email = sp.email
         JOIN users t ON t.id = lp.user_id
WHERE s.id <> t.id
  AND s.status = 'ACTIVE'
  AND s.onboarded_at IS NULL
  AND t.status = 'ACTIVE'
  AND sp.email_verified_at IS NOT NULL
  AND lp.email_verified_at IS NOT NULL
  AND NOT EXISTS (SELECT 1
                  FROM user_auth_providers o
                  WHERE o.user_id = s.id
                    AND (o.provider = 'LOCAL' OR o.email_verified_at IS NULL OR o.email IS DISTINCT FROM lp.email));

UPDATE user_auth_providers p
SET user_id = a.local_user_id
FROM split_accounts a
WHERE p.user_id = a.social_user_id;

DELETE
FROM user_sessions
WHERE user_id IN (SELECT social_user_id FROM split_accounts);

UPDATE users
SET status            = 'DELETED',
    deleted_at        = now(),
    nickname          = '탈퇴한 사용자_' || id,
    bio               = NULL,
    profile_image_url = NULL,
    updated_at        = now()
WHERE id IN (SELECT social_user_id FROM split_accounts);
