-- =============================================================================
-- V030__res.sql  资源管理域（V030–V039）
-- -----------------------------------------------------------------------------
-- 归属：成员1 赵伟博        依赖：V001__core.sql（core_org / core_region / core_person）
-- 号段：V030–V039           日志：L-IMP-80/81   证据：E61–E80
-- 约定：
--   * utf8mb4 / utf8mb4_0900_ai_ci / InnoDB
--   * 主键 BIGINT（雪花，应用生成）；时间存 UTC
--   * 只读引用 core_*，不修改 V001 / V010
--   * 可重复执行：CREATE TABLE IF NOT EXISTS / DROP TRIGGER IF EXISTS + CREATE
--     / CREATE OR REPLACE VIEW；本文件不含 DROP TABLE
-- 业务要点：
--   * 树木按“数量”（棵，INT），草地按“面积”（公顷，DECIMAL(12,2)）；
--     两列并存 + 类型互斥 CHECK，禁止把面积填到数量列，也禁止两种都填。
--   * res_resource_change 只增不删：BEFORE UPDATE/DELETE 触发器 SIGNAL；
--     事务回滚不属于 UPDATE/DELETE，失败回滚仍可撤销本次插入。
--   * 变动类型固定三值：INCREASE 新增 / DECREASE 减少 / UPDATE 更新；
--     迁区不新增第四种类型，用 region_before / region_after 留痕，
--     由 v_res_change_detail 派生 change_kind = 'MIGRATE'。
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 1. 资源台账（当前存量）
--    一行 = 一个可管理的资源单元（同一区域 + 品种的一次建档），不是单株树木。
--    quantity 与 area_ha 互斥：TREE 只允许 quantity；GRASS 只允许 area_ha。
--    允许 0 表示“已清空但保留台账”；有变动记录的资源不能物理删除（FK RESTRICT）。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS res_resource (
  resource_id    BIGINT        NOT NULL                  COMMENT '资源ID（雪花）',
  resource_code  VARCHAR(32)   NOT NULL                  COMMENT '资源编号（业务唯一，RES-yyyyMMdd-00001）',
  resource_type  VARCHAR(8)    NOT NULL                  COMMENT '资源类型：TREE树木 / GRASS草地（与 core_region.region_type 是两套枚举，不得混用）',
  region_id      BIGINT        NOT NULL                  COMMENT '当前所在区域（外键→core_region）',
  org_id         BIGINT        NOT NULL                  COMMENT '数据归属组织（应等于 region.org_id，由服务端注入）',
  species_name   VARCHAR(64)   NOT NULL                  COMMENT '品种名称（如油松、羊草）',
  quantity       INT           NULL                      COMMENT '树木数量（棵）；仅 TREE 非空，GRASS 必须为空',
  area_ha        DECIMAL(12,2) NULL                      COMMENT '草地面积（公顷）；仅 GRASS 非空，TREE 必须为空',
  growth_status  VARCHAR(12)   NOT NULL                  COMMENT '生长状态：SEEDLING幼苗 / GROWING成长期 / MATURE成熟期',
  planted_at     DATE          NOT NULL                  COMMENT '种植时间',
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP                     COMMENT '创建时间(UTC)',
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (resource_id),
  UNIQUE KEY uk_res_code (resource_code),
  KEY idx_res_region_type (region_id, resource_type),
  KEY idx_res_org_type (org_id, resource_type),
  KEY idx_res_type_status (resource_type, growth_status),
  CONSTRAINT fk_res_region FOREIGN KEY (region_id) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_res_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_res_type CHECK (resource_type IN ('TREE','GRASS')),
  CONSTRAINT ck_res_growth CHECK (growth_status IN ('SEEDLING','GROWING','MATURE')),
  CONSTRAINT ck_res_unit_exclusive CHECK (
      (resource_type = 'TREE'  AND quantity IS NOT NULL AND area_ha IS NULL)
   OR (resource_type = 'GRASS' AND area_ha IS NOT NULL AND quantity IS NULL)),
  CONSTRAINT ck_res_quantity CHECK (quantity IS NULL OR quantity >= 0),
  CONSTRAINT ck_res_area CHECK (area_ha IS NULL OR area_ha >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='资源-台账（当前存量；树木数量/草地面积互斥，历史见 res_resource_change）';

-- -----------------------------------------------------------------------------
-- 2. 资源变动记录（append-only 台账流水）
--    一次变动 = 一个维度：数量/面积增减，或状态更新，或迁区。
--    同一事务内同时改多个维度时，拆成多条记录，各自记录 before/after。
--    before/after 采用快照，历史不随台账当前值漂移；resource_type 也快照，
--    这样不 JOIN 台账也能判断数量列/面积列哪个有效。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS res_resource_change (
  change_id       BIGINT        NOT NULL                  COMMENT '变动ID（雪花）',
  resource_id     BIGINT        NOT NULL                  COMMENT '资源（外键→res_resource）',
  org_id          BIGINT        NOT NULL                  COMMENT '变动时资源归属组织（快照）',
  resource_type   VARCHAR(8)    NOT NULL                  COMMENT '变动时资源类型（快照，决定数量/面积哪一列有效）',
  change_type     VARCHAR(16)   NOT NULL                  COMMENT '变动类型：INCREASE新增 / DECREASE减少 / UPDATE更新',
  change_reason   VARCHAR(255)  NOT NULL                  COMMENT '变动原因（必填）',
  quantity_before INT           NULL                      COMMENT '变动前数量（棵）；TREE 必填',
  quantity_after  INT           NULL                      COMMENT '变动后数量（棵）；TREE 必填',
  area_before_ha  DECIMAL(12,2) NULL                      COMMENT '变动前面积（公顷）；GRASS 必填',
  area_after_ha   DECIMAL(12,2) NULL                      COMMENT '变动后面积（公顷）；GRASS 必填',
  growth_before   VARCHAR(12)   NULL                      COMMENT '变动前生长状态；首次 INCREASE 可为空',
  growth_after    VARCHAR(12)   NOT NULL                  COMMENT '变动后生长状态',
  region_before   BIGINT        NOT NULL                  COMMENT '变动前区域（迁区时与 region_after 不同）',
  region_after    BIGINT        NOT NULL                  COMMENT '变动后区域',
  changed_at      DATETIME      NOT NULL                  COMMENT '变动时间(UTC，业务时间)',
  operator_id     BIGINT        NOT NULL                  COMMENT '操作人（外键→core_person）',
  batch_id        VARCHAR(64)   NULL                      COMMENT '批量操作ID / 幂等键；单条变动可为空',
  created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间(UTC)',
  PRIMARY KEY (change_id),
  UNIQUE KEY uk_rc_batch_resource (batch_id, resource_id)
             COMMENT '同一批次对同一资源至多一条变动，重放不会重复记账',
  KEY idx_rc_resource_time (resource_id, changed_at),
  KEY idx_rc_org_time (org_id, changed_at),
  KEY idx_rc_type_time (change_type, changed_at),
  CONSTRAINT fk_rc_resource FOREIGN KEY (resource_id) REFERENCES res_resource (resource_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_rc_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_rc_region_before FOREIGN KEY (region_before) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_rc_region_after FOREIGN KEY (region_after) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_rc_operator FOREIGN KEY (operator_id) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_rc_resource_type CHECK (resource_type IN ('TREE','GRASS')),
  CONSTRAINT ck_rc_change_type CHECK (change_type IN ('INCREASE','DECREASE','UPDATE')),
  CONSTRAINT ck_rc_growth_before CHECK (growth_before IS NULL OR growth_before IN ('SEEDLING','GROWING','MATURE')),
  CONSTRAINT ck_rc_growth_after CHECK (growth_after IN ('SEEDLING','GROWING','MATURE')),
  CONSTRAINT ck_rc_reason CHECK (CHAR_LENGTH(TRIM(change_reason)) > 0),
  CONSTRAINT ck_rc_unit_exclusive CHECK (
      (resource_type = 'TREE'
         AND quantity_before IS NOT NULL AND quantity_after IS NOT NULL
         AND area_before_ha IS NULL AND area_after_ha IS NULL)
   OR (resource_type = 'GRASS'
         AND area_before_ha IS NOT NULL AND area_after_ha IS NOT NULL
         AND quantity_before IS NULL AND quantity_after IS NULL)),
  CONSTRAINT ck_rc_nonneg CHECK (
      (quantity_before IS NULL OR quantity_before >= 0)
      AND (quantity_after  IS NULL OR quantity_after  >= 0)
      AND (area_before_ha  IS NULL OR area_before_ha  >= 0)
      AND (area_after_ha   IS NULL OR area_after_ha   >= 0)),
  CONSTRAINT ck_rc_growth_pair CHECK (
      (growth_before IS NOT NULL) OR (change_type = 'INCREASE')),
  CONSTRAINT ck_rc_inc CHECK (
      change_type <> 'INCREASE'
      OR (resource_type = 'TREE'  AND quantity_after > quantity_before)
      OR (resource_type = 'GRASS' AND area_after_ha > area_before_ha)),
  CONSTRAINT ck_rc_dec CHECK (
      change_type <> 'DECREASE'
      OR (resource_type = 'TREE'  AND quantity_after < quantity_before)
      OR (resource_type = 'GRASS' AND area_after_ha < area_before_ha)),
  CONSTRAINT ck_rc_stock_flat CHECK (
      change_type <> 'UPDATE'
      OR (resource_type = 'TREE'  AND quantity_before = quantity_after)
      OR (resource_type = 'GRASS' AND area_before_ha = area_after_ha)),
  CONSTRAINT ck_rc_update_one_dim CHECK (
      change_type <> 'UPDATE'
      OR (growth_before <> growth_after AND region_before = region_after)
      OR (growth_before = growth_after AND region_before <> region_after)),
  CONSTRAINT ck_rc_stock_region_same CHECK (
      change_type NOT IN ('INCREASE','DECREASE')
      OR (region_before = region_after
          AND (growth_before IS NULL OR growth_before = growth_after)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='资源-变动记录（append-only；before/after 快照，迁区靠 region_before/after 留痕）';

-- -----------------------------------------------------------------------------
-- 3. 只增不删的强制手段
--    触发器不写本表，只 SIGNAL，因此没有递归风险；错误码 1644 (SQLSTATE 45000)。
--    能力边界：TRUNCATE 不触发 DELETE 触发器，但那是 DDL，应用账号不授予该权限；
--    DROP TRIGGER 也是 DDL，只有迁移/管理员可做。事务 ROLLBACK 可撤销本次插入，
--    不属于 UPDATE/DELETE，不破坏“已提交记录只增不删”。
-- -----------------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_res_change_no_update;
CREATE TRIGGER trg_res_change_no_update
BEFORE UPDATE ON res_resource_change
FOR EACH ROW
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'RES_APPEND_ONLY: res_resource_change forbids UPDATE';

DROP TRIGGER IF EXISTS trg_res_change_no_delete;
CREATE TRIGGER trg_res_change_no_delete
BEFORE DELETE ON res_resource_change
FOR EACH ROW
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'RES_APPEND_ONLY: res_resource_change forbids DELETE';

-- =============================================================================
-- 视图：每张回答一个明确问题，单位不混用
-- =============================================================================

-- v_res_region_stock：区域当前存量。
-- 回答“每个区域现在有多少树（棵）、多少草（公顷）”，树木与草地分列，绝不相加。
-- 从 core_region 左连接，没有资源的区域也出现（存量 0），便于发现台账空白。
CREATE OR REPLACE VIEW v_res_region_stock AS
SELECT
  r.region_id,
  r.region_code,
  r.region_name,
  r.region_type,
  r.org_id,
  r.is_active,
  CAST(COALESCE(SUM(CASE WHEN x.resource_type = 'TREE'  THEN x.quantity END), 0) AS SIGNED)
    AS tree_quantity,
  CAST(COALESCE(SUM(CASE WHEN x.resource_type = 'GRASS' THEN x.area_ha END), 0) AS DECIMAL(14,2))
    AS grass_area_ha,
  COUNT(x.resource_id) AS resource_count,
  MAX(x.updated_at)    AS last_updated_at
FROM core_region r
LEFT JOIN res_resource x ON x.region_id = r.region_id
GROUP BY r.region_id, r.region_code, r.region_name, r.region_type, r.org_id, r.is_active;

-- v_res_type_summary：按组织 + 类型 + 生长状态汇总。
-- 回答“某组织下某类资源各生长阶段有多少单元、多少存量”。
-- TREE 行只填 total_quantity（棵），GRASS 行只填 total_area_ha（公顷），另一列为 NULL。
CREATE OR REPLACE VIEW v_res_type_summary AS
SELECT
  x.org_id,
  x.resource_type,
  x.growth_status,
  COUNT(*) AS resource_count,
  CAST(SUM(CASE WHEN x.resource_type = 'TREE'  THEN x.quantity END) AS SIGNED)
    AS total_quantity,
  CAST(SUM(CASE WHEN x.resource_type = 'GRASS' THEN x.area_ha END) AS DECIMAL(14,2))
    AS total_area_ha,
  MAX(x.updated_at) AS last_updated_at
FROM res_resource x
GROUP BY x.org_id, x.resource_type, x.growth_status;

-- v_res_change_detail：变动明细。
-- 回答“谁在何时因为什么改了什么，改前改后是多少；是否迁区”。
-- change_type 仍是三值；change_kind 是展示用派生值（INCREASE/DECREASE/MIGRATE/STATUS_UPDATE）。
CREATE OR REPLACE VIEW v_res_change_detail AS
SELECT
  c.change_id,
  c.resource_id,
  r.resource_code,
  r.species_name,
  c.resource_type,
  c.change_type,
  CASE
    WHEN c.change_type = 'INCREASE' THEN 'INCREASE'
    WHEN c.change_type = 'DECREASE' THEN 'DECREASE'
    WHEN c.region_before <> c.region_after THEN 'MIGRATE'
    ELSE 'STATUS_UPDATE'
  END AS change_kind,
  c.change_reason,
  c.quantity_before,
  c.quantity_after,
  c.area_before_ha,
  c.area_after_ha,
  c.growth_before,
  c.growth_after,
  c.region_before,
  rb.region_name AS region_before_name,
  c.region_after,
  ra.region_name AS region_after_name,
  c.operator_id,
  p.person_name AS operator_name,
  c.changed_at,
  c.batch_id,
  c.org_id
FROM res_resource_change c
JOIN res_resource r ON r.resource_id = c.resource_id
JOIN core_region rb ON rb.region_id = c.region_before
JOIN core_region ra ON ra.region_id = c.region_after
JOIN core_person p ON p.person_id = c.operator_id;

-- =============================================================================
-- 本文件结束。V030–V039 只增不改；后续变更从 V031 起新增迁移。
-- =============================================================================
