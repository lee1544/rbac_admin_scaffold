-- ============================================================
-- Password security hardening.
--
-- must_change_password:
--   1 = the account is still using an initial/reset password and may use the
--       first-login password endpoint without providing the old password.
-- token_version:
--   Included in the JWT. Incrementing it revokes every token issued before a
--   password change/reset.
-- ============================================================

ALTER TABLE t_user
    ADD COLUMN must_change_password TINYINT NOT NULL DEFAULT 0 COMMENT '1=must change initial/reset password',
    ADD COLUMN token_version INT NOT NULL DEFAULT 0 COMMENT 'incremented to revoke existing JWT tokens';

-- Accounts that have never logged in are still using their seeded/reset password.
UPDATE t_user
SET must_change_password = 1
WHERE last_login_time IS NULL;
