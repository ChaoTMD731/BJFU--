-- =============================================================================
-- V021 预警动作审计（接警/结案留痕 + 幂等）
-- -----------------------------------------------------------------------------
-- 需求（§2.1）：接警与结案各留一条动作审计，便于追溯；
--               同请求的有效重放返回首次结果。
-- 实现：每次动作写一行，action ∈ {HANDLE, CLOSE}；
--       idempotency_key 唯一，重放时直接返回该行对应的动作结果。
-- =============================================================================

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS warn_action_log (
  action_id      BIGINT       NOT NULL                  COMMENT '动作ID',
  warn_id        BIGINT       NOT NULL                  COMMENT '预警ID',
  action         VARCHAR(16)  NOT NULL                  COMMENT '动作：HANDLE 接警 / CLOSE 结案',
  from_status    VARCHAR(16)  NOT NULL                  COMMENT '动作前状态',
  to_status      VARCHAR(16)  NOT NULL                  COMMENT '动作后状态',
  person_id      BIGINT       NOT NULL                  COMMENT '动作人（core_person.person_id）',
  account_id     BIGINT       NOT NULL                  COMMENT '动作账号（platform_account.account_id）',
  result_text    VARCHAR(255) NULL                      COMMENT '结案说明',
  idempotency_key VARCHAR(64) NULL                      COMMENT '幂等键',
  created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间(UTC，系统时间)',
  PRIMARY KEY (action_id),
  UNIQUE KEY uk_wal_idem (idempotency_key),
  KEY idx_wal_warn_time (warn_id, created_at),
  KEY idx_wal_person (person_id, created_at),
  CONSTRAINT fk_wal_warn FOREIGN KEY (warn_id) REFERENCES warn_record (warn_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_wal_person FOREIGN KEY (person_id) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_wal_action CHECK (action IN ('HANDLE','CLOSE')),
  CONSTRAINT ck_wal_from CHECK (from_status IN ('PENDING','PROCESSING','CLOSED')),
  CONSTRAINT ck_wal_to CHECK (to_status IN ('PENDING','PROCESSING','CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='预警动作审计（接警/结案，含幂等键）';

-- =============================================================================
-- V021 结束。
-- =============================================================================
