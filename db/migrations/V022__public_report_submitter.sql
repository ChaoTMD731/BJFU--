-- =============================================================================
-- V022 公众反馈：记录提交账号（判权依据）
-- -----------------------------------------------------------------------------
-- 需求（2026-12-04 复核）：
--   1) 详情必须按"真实提交账号"判权；对外可匿名，但本人登录后仍能查自己的回执；
--   2) 同一组织范围内的非提交人不得读取联系方式；
--   3) 提交权限统一为"公众账号登录后提交"。
-- =============================================================================

SET NAMES utf8mb4;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'public_report'
              AND column_name = 'submitted_account_id');
SET @ddl := IF(@c = 0,
  'ALTER TABLE public_report ADD COLUMN submitted_account_id BIGINT NULL COMMENT ''提交账号（platform_account.account_id），判权依据'' AFTER org_id',
  'DO 0');
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @i := (SELECT COUNT(*) FROM information_schema.statistics
            WHERE table_schema = DATABASE() AND table_name = 'public_report'
              AND index_name = 'idx_pr_submitter');
SET @ddl2 := IF(@i = 0,
  'ALTER TABLE public_report ADD KEY idx_pr_submitter (submitted_account_id, created_at)',
  'DO 0');
PREPARE s2 FROM @ddl2; EXECUTE s2; DEALLOCATE PREPARE s2;

-- =============================================================================
-- V022 结束。
-- =============================================================================
