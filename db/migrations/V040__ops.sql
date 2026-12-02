-- =============================================================================
-- V040 设备运维域：设备状态时序 + 巡检维护记录 + 状态告警
-- 契约：docs/db/设备运维-契约.md
-- 归属：成员4（孙明浩）　号段：V040–V049
-- 说明：
--   1) 只读引用 core_device / core_person / core_region / core_device_deployment，
--      不复制设备档案；设备归属区域变更仍以 V001 的部署区间表为唯一真相。
--   2) 状态表是小时级事实表，唯一键 (device_id, collect_at) 保证"一台设备一小时一条"。
--   3) region_id 为采集时区域快照，由触发器按 as-of 半开区间自动填充，业务代码不得手填。
--   4) 电量只允许便携设备（device_type = 'ALARM'）上报，其余设备必须为 NULL，由触发器强制。
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 设备运行状态（小时级事实表，append-only）
--    量级：200 台 × 24 h × 365 d ≈ 175 万行/年，索引按"单设备时间序列"与"按时间巡检"两条路径设计。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS ops_device_status (
  status_id       BIGINT       NOT NULL                    COMMENT '状态ID（雪花）',
  device_id       BIGINT       NOT NULL                    COMMENT '设备（外键→core_device）',
  region_id       BIGINT       NOT NULL                    COMMENT '采集时所在区域（快照，由触发器按 as-of 填充）',
  collect_at      DATETIME     NOT NULL                    COMMENT '采集时间（UTC，整点）',
  run_status      VARCHAR(8)   NOT NULL                    COMMENT '运行状态：NORMAL 正常 / FAULT 故障 / OFFLINE 离线',
  battery_pct     TINYINT UNSIGNED NULL                    COMMENT '电量百分比 0–100；仅便携设备（ALARM）可填，其余必须 NULL',
  signal_strength SMALLINT     NULL                        COMMENT '信号强度 dBm（-120～0）；有线或虚拟测点为 NULL',
  source_type     VARCHAR(16)  NOT NULL DEFAULT 'DEVICE_REPORT'
                  COMMENT '来源：DEVICE_REPORT 设备上报 / SYSTEM_INFER 系统推断 / MANUAL 人工补录',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间(UTC)',
  PRIMARY KEY (status_id),
  UNIQUE KEY uk_sts_device_time (device_id, collect_at)      COMMENT '同一设备同一小时只允许一条（幂等键）',
  KEY idx_sts_time (collect_at)                              COMMENT '按时间巡检、离线扫描',
  KEY idx_sts_region_time (region_id, collect_at)            COMMENT '按区域统计状态',
  CONSTRAINT fk_sts_device FOREIGN KEY (device_id) REFERENCES core_device (device_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_sts_region FOREIGN KEY (region_id) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_sts_run     CHECK (run_status IN ('NORMAL','FAULT','OFFLINE')),
  CONSTRAINT ck_sts_battery CHECK (battery_pct IS NULL OR battery_pct BETWEEN 0 AND 100),
  CONSTRAINT ck_sts_signal  CHECK (signal_strength IS NULL OR signal_strength BETWEEN -120 AND 0),
  CONSTRAINT ck_sts_source  CHECK (source_type IN ('DEVICE_REPORT','SYSTEM_INFER','MANUAL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='设备运行状态（小时级事实表，append-only；region_id 为采集时快照）';

-- -----------------------------------------------------------------------------
-- 2. 状态告警（故障/离线跃迁时由触发器写入；与状态行 1:1，主键即外键）
--    通知由 warn 域消费，本表只负责"本域告警事实"与处置留痕。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS ops_status_alert (
  status_id    BIGINT      NOT NULL                       COMMENT '触发告警的状态行（1:1）',
  device_id    BIGINT      NOT NULL                       COMMENT '设备',
  alert_at     DATETIME    NOT NULL                       COMMENT '告警时刻（UTC，取触发行的 collect_at）',
  alert_status VARCHAR(8)  NOT NULL                       COMMENT '告警状态：FAULT / OFFLINE',
  handled_at   DATETIME    NULL                           COMMENT '处置时间(UTC)，NULL 表示未处置',
  handled_by   BIGINT      NULL                           COMMENT '处置人（外键→core_person）',
  note         VARCHAR(255) NULL                          COMMENT '处置说明',
  created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间(UTC)',
  PRIMARY KEY (status_id),
  UNIQUE KEY uk_alert_device_time (device_id, alert_at)   COMMENT '同一设备同一时刻只告警一次（幂等）',
  KEY idx_alert_open (handled_at, alert_at)               COMMENT '未处置告警清单',
  CONSTRAINT fk_alert_status FOREIGN KEY (status_id) REFERENCES ops_device_status (status_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_alert_device FOREIGN KEY (device_id) REFERENCES core_device (device_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_alert_person FOREIGN KEY (handled_by) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_alert_status CHECK (alert_status IN ('FAULT','OFFLINE')),
  CONSTRAINT ck_alert_handled CHECK (handled_at IS NULL OR handled_at >= alert_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='设备状态告警（故障/离线跃迁触发；幂等键 device_id + alert_at）';

-- -----------------------------------------------------------------------------
-- 3. 巡检与维护记录（业务编号 MNT-yyyyMMdd-00001）
--    before_status 由触发器按 started_at 之前最近一条状态自动填充并校验自洽。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS ops_maintenance (
  maintenance_id   BIGINT       NOT NULL                  COMMENT '维护记录ID（雪花）',
  maintenance_code VARCHAR(32)  NOT NULL                  COMMENT '维护编号（业务唯一，MNT-yyyyMMdd-00001）',
  device_id        BIGINT       NOT NULL                  COMMENT '设备',
  maintenance_type VARCHAR(8)   NOT NULL                  COMMENT '维护类型：INSPECT 巡检 / REPAIR 维修 / REPLACE 更换',
  planned_at       DATETIME     NULL                      COMMENT '派单时间(UTC)',
  started_at       DATETIME     NOT NULL                  COMMENT '开始时间(UTC)',
  finished_at      DATETIME     NULL                      COMMENT '完成时间(UTC)，NULL 表示进行中',
  maintainer_id    BIGINT       NOT NULL                  COMMENT '维护人员（外键→core_person）',
  before_status    VARCHAR(8)   NULL                      COMMENT '维护前状态；NULL 表示无历史状态可比',
  after_status     VARCHAR(8)   NULL                      COMMENT '维护后状态；进行中可为 NULL',
  content          VARCHAR(500) NOT NULL                  COMMENT '维护内容',
  result           VARCHAR(16)  NOT NULL DEFAULT 'DONE'   COMMENT '结果：DONE 完成 / PARTIAL 部分完成 / FAILED 失败',
  cost             DECIMAL(10,2) NULL                     COMMENT '费用（元）',
  remark           VARCHAR(255) NULL                      COMMENT '备注',
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间(UTC)',
  PRIMARY KEY (maintenance_id),
  UNIQUE KEY uk_mnt_code (maintenance_code),
  UNIQUE KEY uk_mnt_device_start (device_id, started_at)  COMMENT '同一设备同一开始时刻只允许一条，防重复派工',
  KEY idx_mnt_device_time (device_id, started_at),
  KEY idx_mnt_type_time (maintenance_type, started_at),
  KEY idx_mnt_person_time (maintainer_id, started_at),
  CONSTRAINT fk_mnt_device FOREIGN KEY (device_id) REFERENCES core_device (device_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_mnt_person FOREIGN KEY (maintainer_id) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_mnt_type   CHECK (maintenance_type IN ('INSPECT','REPAIR','REPLACE')),
  CONSTRAINT ck_mnt_result CHECK (result IN ('DONE','PARTIAL','FAILED')),
  CONSTRAINT ck_mnt_before CHECK (before_status IS NULL OR before_status IN ('NORMAL','FAULT','OFFLINE')),
  CONSTRAINT ck_mnt_after  CHECK (after_status  IS NULL OR after_status  IN ('NORMAL','FAULT','OFFLINE')),
  CONSTRAINT ck_mnt_time   CHECK (finished_at IS NULL OR finished_at >= started_at),
  CONSTRAINT ck_mnt_plan   CHECK (planned_at IS NULL OR started_at >= planned_at),
  CONSTRAINT ck_mnt_cost   CHECK (cost IS NULL OR cost >= 0),
  CONSTRAINT ck_mnt_replace CHECK (maintenance_type <> 'REPLACE' OR after_status IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='设备巡检与维护记录（含维护前后状态，支持状态机回溯）';

-- -----------------------------------------------------------------------------
-- 4. 触发器：状态写入前补 region_id 快照 + 校验电量归属
--    递归防护：只写 NEW 字段或读其它表，不回写本表。
-- -----------------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_ops_status_bi;
DELIMITER $$
CREATE TRIGGER trg_ops_status_bi
BEFORE INSERT ON ops_device_status
FOR EACH ROW
BEGIN
  DECLARE v_region BIGINT DEFAULT NULL;
  DECLARE v_type   VARCHAR(8) DEFAULT NULL;

  -- 4.1 采集时区域：按半开区间 as-of 取当时部署；缺口回落到首次安装区域
  SELECT region_id INTO v_region
    FROM core_device_deployment
   WHERE device_id = NEW.device_id
     AND start_at <= NEW.collect_at
     AND (end_at IS NULL OR end_at > NEW.collect_at)
   ORDER BY start_at DESC
   LIMIT 1;

  IF v_region IS NULL THEN
    SELECT install_region_id INTO v_region
      FROM core_device WHERE device_id = NEW.device_id;
  END IF;

  IF v_region IS NOT NULL THEN
    SET NEW.region_id = v_region;
  END IF;

  -- 4.2 电量只对便携设备（ALARM）有意义，其余设备必须为 NULL
  IF NEW.battery_pct IS NOT NULL THEN
    SELECT device_type INTO v_type FROM core_device WHERE device_id = NEW.device_id;
    IF v_type IS NULL OR v_type <> 'ALARM' THEN
      SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'battery_pct 仅允许便携设备（device_type=ALARM）上报，其余设备必须为 NULL';
    END IF;
  END IF;
END$$
DELIMITER ;

-- -----------------------------------------------------------------------------
-- 5. 触发器：故障/离线"跃迁"时写入告警（幂等，不重复告警）
--    只在 上一条为 NORMAL（或没有上一条）时触发，避免每小时重复告警。
-- -----------------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_ops_status_ai;
DELIMITER $$
CREATE TRIGGER trg_ops_status_ai
AFTER INSERT ON ops_device_status
FOR EACH ROW
BEGIN
  DECLARE v_prev VARCHAR(8) DEFAULT NULL;

  IF NEW.run_status IN ('FAULT','OFFLINE') THEN
    SELECT run_status INTO v_prev
      FROM ops_device_status
     WHERE device_id = NEW.device_id
       AND collect_at < NEW.collect_at
     ORDER BY collect_at DESC
     LIMIT 1;

    IF v_prev IS NULL OR v_prev = 'NORMAL' THEN
      INSERT IGNORE INTO ops_status_alert (status_id, device_id, alert_at, alert_status)
      VALUES (NEW.status_id, NEW.device_id, NEW.collect_at, NEW.run_status);
    END IF;
  END IF;
END$$
DELIMITER ;

-- -----------------------------------------------------------------------------
-- 6. 触发器：维护记录写入前补 before_status，并校验与最近状态自洽
-- -----------------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_ops_mnt_bi;
DELIMITER $$
CREATE TRIGGER trg_ops_mnt_bi
BEFORE INSERT ON ops_maintenance
FOR EACH ROW
BEGIN
  DECLARE v_latest VARCHAR(8) DEFAULT NULL;

  SELECT run_status INTO v_latest
    FROM ops_device_status
   WHERE device_id = NEW.device_id
     AND collect_at <= NEW.started_at
   ORDER BY collect_at DESC
   LIMIT 1;

  IF NEW.before_status IS NULL THEN
    SET NEW.before_status = v_latest;
  ELSEIF v_latest IS NOT NULL AND NEW.before_status <> v_latest THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'before_status 与维护开始前最近一条状态不一致，请先核对状态时序';
  END IF;
END$$
DELIMITER ;

-- -----------------------------------------------------------------------------
-- 7. 视图：设备最新状态
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_ops_device_latest_status AS
SELECT s.device_id,
       s.status_id,
       s.region_id,
       s.collect_at,
       s.run_status,
       s.battery_pct,
       s.signal_strength,
       s.source_type
  FROM (
        SELECT status_id, device_id, region_id, collect_at, run_status,
               battery_pct, signal_strength, source_type,
               ROW_NUMBER() OVER (PARTITION BY device_id ORDER BY collect_at DESC) AS rn
          FROM ops_device_status
       ) AS s
 WHERE s.rn = 1;

-- -----------------------------------------------------------------------------
-- 8. 视图：离线设备清单（以设备上报的 OFFLINE 为准）
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_ops_offline_device AS
SELECT d.device_id,
       d.device_code,
       d.device_name,
       d.device_type,
       d.org_id,
       l.region_id,
       l.collect_at AS last_reported_at,
       TIMESTAMPDIFF(HOUR, l.collect_at, UTC_TIMESTAMP()) AS offline_hours
  FROM v_ops_device_latest_status l
  JOIN core_device d ON d.device_id = l.device_id
 WHERE l.run_status = 'OFFLINE';

-- -----------------------------------------------------------------------------
-- 9. 视图：设备心跳（系统推断离线用；与"设备自报 OFFLINE"区分）
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_ops_device_liveness AS
SELECT d.device_id,
       d.device_code,
       d.device_name,
       d.device_type,
       l.collect_at AS last_seen_at,
       TIMESTAMPDIFF(MINUTE, l.collect_at, UTC_TIMESTAMP()) AS minutes_since_last_seen,
       CASE WHEN l.collect_at IS NULL
                  OR l.collect_at < UTC_TIMESTAMP() - INTERVAL 180 MINUTE
            THEN 1 ELSE 0 END AS stale_flag
  FROM core_device d
  LEFT JOIN v_ops_device_latest_status l ON l.device_id = d.device_id;

-- -----------------------------------------------------------------------------
-- 10. 视图：维护履历（含设备与人员名称，便于报表直接取用）
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_ops_maintenance_history AS
SELECT m.maintenance_id,
       m.maintenance_code,
       m.device_id,
       d.device_code,
       d.device_name,
       m.maintenance_type,
       m.started_at,
       m.finished_at,
       m.maintainer_id,
       p.person_name AS maintainer_name,
       m.before_status,
       m.after_status,
       m.result,
       m.cost
  FROM ops_maintenance m
  JOIN core_device d ON d.device_id = m.device_id
  JOIN core_person p ON p.person_id = m.maintainer_id;

-- -----------------------------------------------------------------------------
-- 11. 视图：未处置告警
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_ops_open_alert AS
SELECT a.status_id,
       a.device_id,
       d.device_code,
       d.device_name,
       a.alert_at,
       a.alert_status,
       TIMESTAMPDIFF(HOUR, a.alert_at, UTC_TIMESTAMP()) AS pending_hours
  FROM ops_status_alert a
  JOIN core_device d ON d.device_id = a.device_id
 WHERE a.handled_at IS NULL;
