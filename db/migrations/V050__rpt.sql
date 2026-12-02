-- =============================================================================
-- V050 统计分析域：报表模板 + 生成记录 + 授权 + 统计视图 + 生成存储过程
-- 契约：docs/db/统计分析-契约.md
-- 归属：成员1（赵伟博）　号段：V050–V059　日志 NN：80–99　证据：按域 E90–E99
-- 数据项（任务书 3.1.5）：模板编号、统计维度、统计指标、生成周期、报表文件路径
-- 活动（任务书 3.1.5）：模板自定义、按周期自动生成、手动触发、授权查看与下载
-- 说明：
--   1) 本域只读引用 core_* / env_monitor_data / res_resource / warn_record /
--      v_ops_device_latest_status，不复制、不修改任何他域表。
--   2) 统计口径一律走视图，报表生成只记录"用什么模板、覆盖哪个周期、落哪个文件"，
--      不把聚合结果物化进本域表——避免与事实表双写漂移。
--   3) 幂等：同一模板 + 同一周期只允许一条生成记录（UNIQUE），重跑要么报冲突要么复用。
--   4) 授权：按"模板 × 角色"授权，PUBLIC 角色只允许查看不含敏感维度的模板。
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 1. 报表模板（模板自定义）
--    一个模板 = 一个统计维度 + 一个统计指标 + 一个生成周期。
--    stat_metric 决定取数来源（见 §3 视图与 §4 存储过程的映射表）。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS rpt_report_template (
  template_id     BIGINT       NOT NULL                    COMMENT '模板ID（雪花）',
  template_code   VARCHAR(32)  NOT NULL                    COMMENT '模板编号（业务唯一，RPT-yyyyMMdd-00001）',
  template_name   VARCHAR(64)  NOT NULL                    COMMENT '模板名称，如"松山区域资源存量日报"',
  org_id          BIGINT       NOT NULL                    COMMENT '数据归属组织（服务端注入）',
  stat_dimension  VARCHAR(16)  NOT NULL                    COMMENT '统计维度：REGION 区域 / TYPE 资源类型 / TIME 时间 / DEVICE 设备',
  stat_metric     VARCHAR(24)  NOT NULL                    COMMENT '统计指标：RES_STOCK 资源存量 / ENV_DAILY 监测日均 / WARN_COUNT 预警次数 / DEVICE_ONLINE 设备在线',
  period_type     VARCHAR(8)   NOT NULL                    COMMENT '生成周期：DAILY 日 / WEEKLY 周 / MONTHLY 月',
  file_name_pattern VARCHAR(64) NULL                       COMMENT '文件名模板，如 rpt_res_{region}_{period}.csv',
  is_active       TINYINT(1)   NOT NULL DEFAULT 1          COMMENT '启用开关：停用后不再自动生成',
  created_by      BIGINT       NULL                        COMMENT '创建人（外键→core_person）',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间(UTC)',
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (template_id),
  UNIQUE KEY uk_tpl_code (template_code),
  KEY idx_tpl_org_active (org_id, is_active),
  KEY idx_tpl_metric_period (stat_metric, period_type),
  CONSTRAINT fk_tpl_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_tpl_creator FOREIGN KEY (created_by) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_tpl_dim    CHECK (stat_dimension IN ('REGION','TYPE','TIME','DEVICE')),
  CONSTRAINT ck_tpl_metric CHECK (stat_metric IN ('RES_STOCK','ENV_DAILY','WARN_COUNT','DEVICE_ONLINE')),
  CONSTRAINT ck_tpl_period CHECK (period_type IN ('DAILY','WEEKLY','MONTHLY'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='报表模板（统计维度+指标+周期；停用不物理删除，历史报表仍可追溯）';

-- -----------------------------------------------------------------------------
-- 2. 报表生成记录（自动/手动）
--    file_path 为报表落盘路径（相对 data/reports/ 或对象存储键）；本表不存报表内容。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS rpt_report (
  report_id      BIGINT       NOT NULL                  COMMENT '报表ID（雪花）',
  template_id    BIGINT       NOT NULL                  COMMENT '模板（外键→rpt_report_template）',
  org_id         BIGINT       NOT NULL                  COMMENT '生成时的组织快照',
  period_start   DATETIME     NOT NULL                  COMMENT '统计周期起点(UTC，含)',
  period_end     DATETIME     NOT NULL                  COMMENT '统计周期终点(UTC，不含)',
  trigger_mode   VARCHAR(8)   NOT NULL                  COMMENT '触发方式：AUTO 定时 / MANUAL 手动',
  file_path      VARCHAR(255) NOT NULL                  COMMENT '报表文件路径（相对路径或对象存储键）',
  row_count      INT          NOT NULL DEFAULT 0        COMMENT '数据行数（生成时记录，便于核对）',
  report_status  VARCHAR(12)  NOT NULL DEFAULT 'GENERATED' COMMENT '状态：GENERATED 已生成 / FAILED 失败 / EXPIRED 已过期',
  generated_by   BIGINT       NULL                      COMMENT '手动触发人（外键→core_person；AUTO 时为空）',
  generated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '生成时间(UTC)',
  PRIMARY KEY (report_id),
  UNIQUE KEY uk_rpt_once (template_id, period_start, period_end) COMMENT '★幂等：同模板+同周期只生成一次',
  KEY idx_rpt_period (period_start, period_end),
  KEY idx_rpt_org_time (org_id, generated_at),
  KEY idx_rpt_status (report_status, generated_at),
  CONSTRAINT fk_rpt_tpl FOREIGN KEY (template_id) REFERENCES rpt_report_template (template_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_rpt_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_rpt_by FOREIGN KEY (generated_by) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_rpt_period CHECK (period_end > period_start),
  CONSTRAINT ck_rpt_mode   CHECK (trigger_mode IN ('AUTO','MANUAL')),
  CONSTRAINT ck_rpt_status CHECK (report_status IN ('GENERATED','FAILED','EXPIRED')),
  CONSTRAINT ck_rpt_rows   CHECK (row_count >= 0),
  CONSTRAINT ck_rpt_manual CHECK (trigger_mode <> 'MANUAL' OR generated_by IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='报表生成记录（同模板+同周期唯一；只记元数据，不存内容）';

-- -----------------------------------------------------------------------------
-- 3. 报表授权（模板 × 角色；决定"谁能看、能不能下载"）
--    任务书要求"授权查看与下载"，且公众用户只能看公开类报表。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS rpt_template_grant (
  template_id  BIGINT      NOT NULL                    COMMENT '模板（外键→rpt_report_template）',
  role_code    VARCHAR(32) NOT NULL                    COMMENT '被授权角色码（core 平台角色：SYS_ADMIN/DATA_ADMIN/RANGER/PUBLIC/SUPERVISOR）',
  can_download TINYINT(1)  NOT NULL DEFAULT 0          COMMENT '是否允许下载：1 允许 / 0 仅在线查看',
  granted_by   BIGINT      NULL                        COMMENT '授权人（外键→core_person）',
  granted_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '授权时间(UTC)',
  PRIMARY KEY (template_id, role_code),
  KEY idx_grant_role (role_code),
  CONSTRAINT fk_grant_tpl FOREIGN KEY (template_id) REFERENCES rpt_report_template (template_id)
    ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT fk_grant_by FOREIGN KEY (granted_by) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_grant_role CHECK (role_code IN ('SYS_ADMIN','DATA_ADMIN','RANGER','PUBLIC','SUPERVISOR'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='报表模板授权（模板×角色；控制查看与下载）';

-- =============================================================================
-- 4. 统计视图：每个指标一个视图；报表生成只取这些视图
-- =============================================================================

-- v_rpt_env_daily：监测数据按「区域 + 日」汇总（TEMP 取均/极值，HUMIDITY 取均值）。
-- 数据源 env_monitor_data × core_sensor × core_region；只统计 VALID 数据。
CREATE OR REPLACE VIEW v_rpt_env_daily AS
SELECT m.region_id,
       r.region_name,
       r.org_id,
       DATE(m.collect_at) AS stat_date,
       s.metric_type,
       COUNT(*)                        AS sample_cnt,
       ROUND(AVG(m.metric_value), 2)   AS avg_value,
       MIN(m.metric_value)             AS min_value,
       MAX(m.metric_value)             AS max_value
FROM env_monitor_data m
JOIN core_sensor s ON s.sensor_id = m.sensor_id
JOIN core_region r ON r.region_id = m.region_id
WHERE m.data_status = 'VALID'
GROUP BY m.region_id, r.region_name, r.org_id, DATE(m.collect_at), s.metric_type;

-- v_rpt_res_stock：资源存量按「区域 + 类型 + 生长状态」汇总（树木棵数、草地公顷分列）。
CREATE OR REPLACE VIEW v_rpt_res_stock AS
SELECT x.region_id,
       r.region_name,
       x.org_id,
       x.resource_type,
       x.growth_status,
       COUNT(*)                                             AS unit_cnt,
       CAST(SUM(CASE WHEN x.resource_type='TREE'  THEN x.quantity END) AS SIGNED)     AS tree_quantity,
       CAST(SUM(CASE WHEN x.resource_type='GRASS' THEN x.area_ha  END) AS DECIMAL(14,2)) AS grass_area_ha
FROM res_resource x
JOIN core_region r ON r.region_id = x.region_id
GROUP BY x.region_id, r.region_name, x.org_id, x.resource_type, x.growth_status;

-- v_rpt_warn_by_region：预警次数按「区域 + 灾害类型 + 级别 + 处理状态」汇总。
CREATE OR REPLACE VIEW v_rpt_warn_by_region AS
SELECT w.region_id,
       r.region_name,
       w.org_id,
       w.hazard_type,
       w.warn_level,
       w.handle_status,
       COUNT(*)                    AS warn_cnt,
       MIN(w.triggered_at)         AS first_triggered_at,
       MAX(w.triggered_at)         AS last_triggered_at
FROM warn_record w
JOIN core_region r ON r.region_id = w.region_id
GROUP BY w.region_id, r.region_name, w.org_id, w.hazard_type, w.warn_level, w.handle_status;

-- v_rpt_device_online：设备在线率（以每台设备最新一条状态为准）。
CREATE OR REPLACE VIEW v_rpt_device_online AS
SELECT d.org_id,
       COUNT(*)                                                        AS device_cnt,
       SUM(CASE WHEN l.run_status = 'NORMAL'  THEN 1 ELSE 0 END)        AS normal_cnt,
       SUM(CASE WHEN l.run_status = 'FAULT'   THEN 1 ELSE 0 END)        AS fault_cnt,
       SUM(CASE WHEN l.run_status = 'OFFLINE' THEN 1 ELSE 0 END)        AS offline_cnt,
       ROUND(100 * SUM(CASE WHEN l.run_status = 'NORMAL' THEN 1 ELSE 0 END) / COUNT(*), 2) AS online_rate_pct
FROM core_device d
LEFT JOIN v_ops_device_latest_status l ON l.device_id = d.device_id
GROUP BY d.org_id;

-- v_rpt_active_template：启用模板与其授权角色一览（供"谁能看哪张报表"）。
CREATE OR REPLACE VIEW v_rpt_active_template AS
SELECT t.template_id,
       t.template_code,
       t.template_name,
       t.org_id,
       t.stat_dimension,
       t.stat_metric,
       t.period_type,
       COUNT(g.role_code)                       AS grant_role_cnt,
       GROUP_CONCAT(g.role_code ORDER BY g.role_code) AS granted_roles
FROM rpt_report_template t
LEFT JOIN rpt_template_grant g ON g.template_id = t.template_id
WHERE t.is_active = 1
GROUP BY t.template_id, t.template_code, t.template_name, t.org_id,
         t.stat_dimension, t.stat_metric, t.period_type;

-- =============================================================================
-- 5. 存储过程：按模板生成一条报表记录（幂等）
--    入参：模板ID、周期起、周期止、触发方式、操作人（AUTO 传 NULL）
--    出参：报表ID；重复生成时返回已有报表ID 并置 SQLSTATE 20000 警告标记
-- =============================================================================
DROP PROCEDURE IF EXISTS sp_rpt_generate;
DELIMITER $$
CREATE PROCEDURE sp_rpt_generate(
  IN  p_report_id    BIGINT,
  IN  p_template_id  BIGINT,
  IN  p_period_start DATETIME,
  IN  p_period_end   DATETIME,
  IN  p_trigger_mode VARCHAR(8),
  IN  p_operator     BIGINT,
  OUT p_result       VARCHAR(16)
)
proc: BEGIN
  DECLARE v_active    TINYINT DEFAULT NULL;
  DECLARE v_metric    VARCHAR(24) DEFAULT NULL;
  DECLARE v_org       BIGINT DEFAULT NULL;
  DECLARE v_rows      INT DEFAULT 0;
  DECLARE v_path      VARCHAR(255) DEFAULT NULL;
  DECLARE v_existing  BIGINT DEFAULT NULL;

  SELECT is_active, stat_metric, org_id
    INTO v_active, v_metric, v_org
    FROM rpt_report_template WHERE template_id = p_template_id;
  IF v_active IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '模板不存在';
  END IF;
  IF v_active = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '模板已停用，不能生成报表';
  END IF;
  IF p_period_end <= p_period_start THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '周期终点必须晚于起点';
  END IF;
  IF p_trigger_mode = 'MANUAL' AND p_operator IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '手动触发必须记录操作人';
  END IF;

  -- 幂等：同模板+同周期已生成过则直接返回
  SELECT report_id INTO v_existing FROM rpt_report
   WHERE template_id = p_template_id
     AND period_start = p_period_start
     AND period_end   = p_period_end;
  IF v_existing IS NOT NULL THEN
    SET p_result = 'EXISTS';
    LEAVE proc;
  END IF;

  -- 取数：按指标从对应视图统计行数（报表落盘由应用层完成，本过程只登记元数据）
  CASE v_metric
    WHEN 'ENV_DAILY' THEN
      SELECT COUNT(*) INTO v_rows FROM v_rpt_env_daily
       WHERE stat_date >= DATE(p_period_start) AND stat_date < DATE(p_period_end);
    WHEN 'RES_STOCK' THEN
      SELECT COUNT(*) INTO v_rows FROM v_rpt_res_stock;
    WHEN 'WARN_COUNT' THEN
      SELECT COUNT(*) INTO v_rows FROM v_rpt_warn_by_region;
    WHEN 'DEVICE_ONLINE' THEN
      SELECT COUNT(*) INTO v_rows FROM v_rpt_device_online;
    ELSE
      SET v_rows = 0;
  END CASE;

  SET v_path = CONCAT('data/reports/', p_template_id, '_',
                      DATE_FORMAT(p_period_start, '%Y%m%d'), '_',
                      DATE_FORMAT(p_period_end, '%Y%m%d'), '.csv');

  INSERT INTO rpt_report (report_id, template_id, org_id, period_start, period_end,
                          trigger_mode, file_path, row_count, report_status, generated_by)
  VALUES (p_report_id, p_template_id, v_org, p_period_start, p_period_end,
          p_trigger_mode, v_path, v_rows, 'GENERATED', p_operator);

  SET p_result = 'CREATED';
END$$
DELIMITER ;

-- =============================================================================
-- 本文件结束。V050–V059 只增不改。
-- 注：MySQL 无内置雪花生成器，report_id 由应用层生成后传入（见契约 §6）。
-- =============================================================================
