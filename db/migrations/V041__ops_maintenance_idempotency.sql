-- =============================================================================
-- V041 设备维护幂等键
-- -----------------------------------------------------------------------------
-- 需求（§4.1）：POST /ops/maintenances 携带 Idempotency-Key，
--               有效重放返回 200 与**原记录**（首次成功返回 201）。
-- 实现：新增可空唯一列；历史记录为 NULL（唯一索引允许多个 NULL）。
-- =============================================================================

SET NAMES utf8mb4;

-- 幂等列（可重复执行：先查再 ALTER）
SET @has_col := (
  SELECT COUNT(*) FROM information_schema.columns
   WHERE table_schema = DATABASE() AND table_name = 'ops_maintenance'
     AND column_name = 'idempotency_key');
SET @ddl := IF(@has_col = 0,
  'ALTER TABLE ops_maintenance ADD COLUMN idempotency_key VARCHAR(64) NULL COMMENT ''登记幂等键'' AFTER remark',
  'DO 0');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_idx := (
  SELECT COUNT(*) FROM information_schema.statistics
   WHERE table_schema = DATABASE() AND table_name = 'ops_maintenance'
     AND index_name = 'uk_mnt_idem');
SET @ddl2 := IF(@has_idx = 0,
  'ALTER TABLE ops_maintenance ADD UNIQUE KEY uk_mnt_idem (idempotency_key)',
  'DO 0');
PREPARE stmt2 FROM @ddl2;
EXECUTE stmt2;
DEALLOCATE PREPARE stmt2;

-- =============================================================================
-- V041 结束。
-- =============================================================================
