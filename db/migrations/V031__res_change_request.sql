-- =============================================================================
-- V031 资源变更申请与审批（P1 完整审批链）
-- -----------------------------------------------------------------------------
-- 设计要点（对应 docs/web/回执与提案/2026-12-04-预警资源运维写入与审核需求.md §3）：
--   1) 一张申请 = 一个组织 + 一个变更维度（生长状态）+ 一个目标状态；
--   2) 提交只写申请与快照，**不动台账与流水**；
--   3) 审批通过时在同一事务里写台账 + 追加流水（流水 change_type=UPDATE）；
--   4) version 每次状态变化 +1，用于乐观并发（审核人提交 version 不符返回 409）；
--   5) Idempotency-Key 唯一，重放返回首次结果（不重复建单）。
-- =============================================================================

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS res_change_request (
  request_id        BIGINT       NOT NULL                  COMMENT '申请ID',
  request_code      VARCHAR(32)  NOT NULL                  COMMENT '申请编号（REQ-yyyyMMdd-00001）',
  org_id            BIGINT       NOT NULL                  COMMENT '归属组织（= 目标资源 org_id）',
  status            VARCHAR(16)  NOT NULL DEFAULT 'PENDING_REVIEW'
                    COMMENT '状态：PENDING_REVIEW 待审核 / APPROVED 已通过 / REJECTED 已退回',
  version           INT          NOT NULL DEFAULT 1        COMMENT '乐观版本号，每次状态变化 +1',
  growth_status     VARCHAR(12)  NOT NULL                  COMMENT '目标生长状态',
  reason            VARCHAR(255) NOT NULL                  COMMENT '申请理由',
  item_count        INT          NOT NULL                  COMMENT '资源条数（1–100）',
  submitted_by      BIGINT       NOT NULL                  COMMENT '提交人（platform_account.account_id）',
  submitted_person  BIGINT       NULL                      COMMENT '提交人绑定的人员（core_person.person_id）',
  submitted_at      DATETIME     NOT NULL                  COMMENT '提交时间(UTC)',
  reviewed_by       BIGINT       NULL                      COMMENT '审核人（account_id）',
  reviewed_person   BIGINT       NULL                      COMMENT '审核人人员ID',
  reviewed_at       DATETIME     NULL                      COMMENT '审核时间(UTC)',
  review_reason     VARCHAR(255) NULL                      COMMENT '退回原因',
  applied_at        DATETIME     NULL                      COMMENT '生效时间(UTC)',
  applied_batch_id  VARCHAR(64)  NULL                      COMMENT '生效批次（关联 res_resource_change.batch_id）',
  applied_count     INT          NOT NULL DEFAULT 0        COMMENT '生效条数',
  idempotency_key   VARCHAR(64)  NULL                      COMMENT '提交幂等键',
  created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间(UTC)',
  PRIMARY KEY (request_id),
  UNIQUE KEY uk_rcr_code (request_code),
  UNIQUE KEY uk_rcr_idem (idempotency_key),
  KEY idx_rcr_status_time (status, submitted_at),
  KEY idx_rcr_org_status (org_id, status),
  KEY idx_rcr_submitter (submitted_by, submitted_at),
  CONSTRAINT fk_rcr_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_rcr_status CHECK (status IN ('PENDING_REVIEW','APPROVED','REJECTED')),
  CONSTRAINT ck_rcr_growth CHECK (growth_status IN ('SEEDLING','GROWING','MATURE')),
  CONSTRAINT ck_rcr_items  CHECK (item_count BETWEEN 1 AND 100),
  CONSTRAINT ck_rcr_reason CHECK (CHAR_LENGTH(TRIM(reason)) BETWEEN 2 AND 255),
  CONSTRAINT ck_rcr_version CHECK (version >= 1),
  CONSTRAINT ck_rcr_review CHECK (
    (status = 'PENDING_REVIEW' AND reviewed_at IS NULL)
    OR (status IN ('APPROVED','REJECTED') AND reviewed_at IS NOT NULL AND reviewed_by IS NOT NULL)),
  CONSTRAINT ck_rcr_reject_reason CHECK (status <> 'REJECTED' OR CHAR_LENGTH(TRIM(IFNULL(review_reason,''))) > 0),
  CONSTRAINT ck_rcr_apply CHECK (
    (status = 'APPROVED' AND applied_at IS NOT NULL)
    OR (status <> 'APPROVED' AND applied_at IS NULL AND applied_count = 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='资源变更申请（审批链：提交只写申请，通过才写台账与流水）';

CREATE TABLE IF NOT EXISTS res_change_request_item (
  request_id     BIGINT       NOT NULL                  COMMENT '申请ID',
  resource_id    BIGINT       NOT NULL                  COMMENT '资源ID',
  resource_code  VARCHAR(32)  NOT NULL                  COMMENT '资源编号快照',
  species_name   VARCHAR(64)  NOT NULL                  COMMENT '品种快照',
  region_id      BIGINT       NOT NULL                  COMMENT '片区快照',
  org_id         BIGINT       NOT NULL                  COMMENT '组织快照',
  before_growth  VARCHAR(12)  NOT NULL                  COMMENT '提交时生长状态',
  after_growth   VARCHAR(12)  NOT NULL                  COMMENT '目标生长状态',
  PRIMARY KEY (request_id, resource_id),
  KEY idx_rcri_resource (resource_id),
  CONSTRAINT fk_rcri_request FOREIGN KEY (request_id) REFERENCES res_change_request (request_id)
    ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT fk_rcri_resource FOREIGN KEY (resource_id) REFERENCES res_resource (resource_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_rcri_before CHECK (before_growth IN ('SEEDLING','GROWING','MATURE')),
  CONSTRAINT ck_rcri_after  CHECK (after_growth  IN ('SEEDLING','GROWING','MATURE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='资源变更申请明细（提交时快照，审批时用于比对）';

-- 申请列表视图（摘要：含提交人/审核人显示名）
CREATE OR REPLACE VIEW v_res_change_request_summary AS
SELECT r.request_id, r.request_code, r.org_id, r.status, r.version, r.growth_status,
       r.reason, r.item_count, r.submitted_at, r.reviewed_at, r.review_reason,
       r.applied_at, r.applied_count,
       r.submitted_by, sp.person_name AS submitted_person_name,
       r.reviewed_by,  rp.person_name AS reviewed_person_name
  FROM res_change_request r
  LEFT JOIN platform_account sa ON sa.account_id = r.submitted_by
  LEFT JOIN core_person sp ON sp.person_id = COALESCE(r.submitted_person, sa.person_id)
  LEFT JOIN platform_account ra ON ra.account_id = r.reviewed_by
  LEFT JOIN core_person rp ON rp.person_id = COALESCE(r.reviewed_person, ra.person_id);

-- =============================================================================
-- V031 结束。
-- =============================================================================
