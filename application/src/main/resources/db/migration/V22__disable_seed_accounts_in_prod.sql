-- ========================================
-- NovaLedger Flyway Migration V22
-- 正式環境停用 V12 內建帳號（同一組已知密碼）
--
-- 只在 spring.flyway.placeholders.disable_seed_accounts=1 時生效（prod profile 設定）；
-- 本機開發與測試為 0，不影響這些帳號。
-- 只停用（ENABLED=FALSE），不刪除帳號與資料。
-- 需要管理員時，把自己註冊的帳號 IS_SYSTEM_ADMIN 手動改成 TRUE。
-- ========================================

UPDATE users
SET ENABLED = FALSE, UPDATED_AT = NOW()
WHERE USERNAME IN ('sys_admin', 'alice', 'bob', 'son')
  AND ${disable_seed_accounts} = 1;
