-- =============================================================================
-- V042 幂等作用域与请求哈希、审计追踪号
-- -----------------------------------------------------------------------------
-- 背景（需求 §5）：幂等记录按「调用账号 + 动作 + 业务对象 + Key」隔离，
--                同 Key 同内容返回首次结果，同 Key 不同内容返回 409；
--                审计至少包含操作者账号、关联人员、目标、动作、前后状态、原因、UTC、traceId。
-- 实现：
--   1) 幂等键列继续用 VARCHAR(64)，但服务层写入的是「作用域字符串的 SHA-256」；
--   2) 新增 request_hash 保存请求内容哈希，用于判定"同 Key 不同内容"；
--   3) warn_action_log 新增 trace_id。
-- =============================================================================

SET NAMES utf8mb4;

-- warn_action_log.request_hash
SET @c1 := (SELECT COUNT(*) FROM information_schema.columns
             WHERE table_schema = DATABASE() AND table_name = 'warn_action_log' AND column_name = 'request_hash');
SET @s1 := IF(@c1 = 0,
  'ALTER TABLE warn_action_log ADD COLUMN request_hash VARCHAR(64) NULL COMMENT ''请求内容哈希（同 Key 不同内容判 409）'' AFTER idempotency_key',
  'DO 0');
PREPARE p1 FROM @s1; EXECUTE p1; DEALLOCATE PREPARE p1;

-- warn_action_log.trace_id
SET @c2 := (SELECT COUNT(*) FROM information_schema.columns
             WHERE table_schema = DATABASE() AND table_name = 'warn_action_log' AND column_name = 'trace_id');
SET @s2 := IF(@c2 = 0,
  'ALTER TABLE warn_action_log ADD COLUMN trace_id VARCHAR(64) NULL COMMENT ''本次请求追踪号'' AFTER request_hash',
  'DO 0');
PREPARE p2 FROM @s2; EXECUTE p2; DEALLOCATE PREPARE p2;

-- ops_maintenance.request_hash
SET @c3 := (SELECT COUNT(*) FROM information_schema.columns
             WHERE table_schema = DATABASE() AND table_name = 'ops_maintenance' AND column_name = 'request_hash');
SET @s3 := IF(@c3 = 0,
  'ALTER TABLE ops_maintenance ADD COLUMN request_hash VARCHAR(64) NULL COMMENT ''请求内容哈希'' AFTER idempotency_key',
  'DO 0');
PREPARE p3 FROM @s3; EXECUTE p3; DEALLOCATE PREPARE p3;

-- res_change_request.request_hash
SET @c4 := (SELECT COUNT(*) FROM information_schema.columns
             WHERE table_schema = DATABASE() AND table_name = 'res_change_request' AND column_name = 'request_hash');
SET @s4 := IF(@c4 = 0,
  'ALTER TABLE res_change_request ADD COLUMN request_hash VARCHAR(64) NULL COMMENT ''请求内容哈希'' AFTER idempotency_key',
  'DO 0');
PREPARE p4 FROM @s4; EXECUTE p4; DEALLOCATE PREPARE p4;

-- =============================================================================
-- V042 结束。
-- =============================================================================
