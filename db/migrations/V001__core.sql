-- =============================================================================
-- V001__core.sql  共享内核 v1.0（冻结）
-- -----------------------------------------------------------------------------
-- 归属：平台域（组长）          号段：V001–V009
-- 约定：
--   * 字符集 utf8mb4 / 排序规则 utf8mb4_0900_ai_ci / 引擎 InnoDB
--   * 主键 BIGINT（雪花，应用生成，非自增）——避免多实例自增冲突
--   * 时间字段存 UTC；created_at/updated_at 由数据库默认值维护
--   * 可重复执行：全部 CREATE TABLE IF NOT EXISTS / CREATE OR REPLACE VIEW
--   * 组织隔离：所有业务表必须带 org_id，由服务端注入（前端传入一律忽略）
-- 变更策略：本文件为冻结版，已合并后不再修改，变更请新增 V00x 迁移 + ADR
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 1. 组织（多层级树：林场 → 管护站 → 护林点）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS core_org (
  org_id      BIGINT       NOT NULL                   COMMENT '组织ID（雪花）',
  parent_id   BIGINT       NULL                       COMMENT '上级组织ID；林场为NULL',
  org_path    VARCHAR(255) NOT NULL                   COMMENT '层级路径，形如 /1/2/4/，用于子树前缀查询',
  org_level   TINYINT      NOT NULL                   COMMENT '层级：0林场 1管护站 2护林点',
  org_type    VARCHAR(8)   NOT NULL                   COMMENT '组织类型：FARM/STATION/POST',
  org_name    VARCHAR(64)  NOT NULL                   COMMENT '组织名称',
  org_code    VARCHAR(32)  NOT NULL                   COMMENT '组织编码（业务唯一）',
  is_active   TINYINT(1)   NOT NULL DEFAULT 1         COMMENT '是否启用：1启用 0停用（停用不物理删除）',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP                     COMMENT '创建时间(UTC)',
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (org_id),
  UNIQUE KEY uk_org_code (org_code),
  UNIQUE KEY uk_org_path (org_path),
  KEY idx_org_parent (parent_id),
  CONSTRAINT fk_org_parent FOREIGN KEY (parent_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_org_type  CHECK (org_type IN ('FARM','STATION','POST')),
  CONSTRAINT ck_org_level CHECK (org_level BETWEEN 0 AND 2),
  CONSTRAINT ck_org_root  CHECK (
      (org_level = 0 AND parent_id IS NULL)
   OR (org_level > 0 AND parent_id IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='核心-组织（多层级树，数据归属的根）';

-- -----------------------------------------------------------------------------
-- 2. 人员（业务身份；与登录账号分离）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS core_person (
  person_id     BIGINT      NOT NULL                  COMMENT '人员ID（雪花）',
  person_code   VARCHAR(32) NOT NULL                  COMMENT '人员编码（业务唯一）',
  person_name   VARCHAR(32) NOT NULL                  COMMENT '姓名',
  phone         VARCHAR(20) NULL                      COMMENT '联系电话（对外需脱敏，仅末四位可见）',
  org_id        BIGINT      NULL                      COMMENT '所属组织',
  employ_status VARCHAR(8)  NOT NULL DEFAULT 'ACTIVE' COMMENT '在职状态：ACTIVE/LEAVE/RESIGNED',
  created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP                     COMMENT '创建时间(UTC)',
  updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (person_id),
  UNIQUE KEY uk_person_code (person_code),
  KEY idx_person_org (org_id),
  CONSTRAINT fk_person_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_person_status CHECK (employ_status IN ('ACTIVE','LEAVE','RESIGNED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='核心-人员（业务身份，离职不物理删除）';

-- -----------------------------------------------------------------------------
-- 3. 区域（森林/草地；挂组织，支持多层级归属）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS core_region (
  region_id   BIGINT        NOT NULL                  COMMENT '区域ID（雪花）',
  region_code VARCHAR(32)   NOT NULL                  COMMENT '区域编码（业务唯一）',
  region_name VARCHAR(64)   NOT NULL                  COMMENT '区域名称',
  region_type VARCHAR(8)    NOT NULL                  COMMENT '区域类型：FOREST森林/GRASS草地',
  org_id      BIGINT        NOT NULL                  COMMENT '数据归属组织',
  longitude   DECIMAL(10,7) NOT NULL                  COMMENT '经度（-180~180）',
  latitude    DECIMAL(10,7) NOT NULL                  COMMENT '纬度（-90~90）',
  area_ha     DECIMAL(12,2) NULL                      COMMENT '面积（公顷），可为空',
  is_active   TINYINT(1)    NOT NULL DEFAULT 1        COMMENT '是否启用',
  created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP                     COMMENT '创建时间(UTC)',
  updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (region_id),
  UNIQUE KEY uk_region_code (region_code),
  KEY idx_region_org (org_id),
  KEY idx_region_type (region_type),
  CONSTRAINT fk_region_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_region_type CHECK (region_type IN ('FOREST','GRASS')),
  CONSTRAINT ck_region_lon  CHECK (longitude BETWEEN -180 AND 180),
  CONSTRAINT ck_region_lat  CHECK (latitude  BETWEEN  -90 AND  90),
  CONSTRAINT ck_region_area CHECK (area_ha IS NULL OR area_ha > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='核心-区域（森林/草地，部署与业务的挂靠点）';

-- -----------------------------------------------------------------------------
-- 4. 设备（资产档案，设备编号唯一）
--    说明：install_region_id 是「首次安装区域」这一历史事实，永不修改；
--          设备当前所在区域由 core_device_deployment + v_device_current_deploy 推导。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS core_device (
  device_id         BIGINT      NOT NULL              COMMENT '设备ID（雪花）',
  device_code       VARCHAR(32) NOT NULL              COMMENT '设备编号（业务唯一，厂商/资产编号）',
  device_name       VARCHAR(64) NOT NULL              COMMENT '设备名称',
  device_type       VARCHAR(8)  NOT NULL              COMMENT '设备类型：SENSOR/CAMERA/ALARM',
  model             VARCHAR(64) NULL                  COMMENT '型号规格',
  purchased_at      DATE        NULL                  COMMENT '采购日期',
  warranty_until    DATE        NULL                  COMMENT '质保到期日',
  install_region_id BIGINT      NOT NULL              COMMENT '首次安装区域（历史事实，不改）',
  install_person_id BIGINT      NULL                  COMMENT '安装人员',
  install_at        DATETIME    NOT NULL              COMMENT '安装时间(UTC)',
  org_id            BIGINT      NOT NULL              COMMENT '数据归属组织',
  is_active         TINYINT(1)  NOT NULL DEFAULT 1    COMMENT '是否在用',
  created_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP                     COMMENT '创建时间(UTC)',
  updated_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (device_id),
  UNIQUE KEY uk_device_code (device_code),
  UNIQUE KEY uk_device_id_type (device_id, device_type) COMMENT '供 core_sensor 复合外键引用，保证子类型一致',
  KEY idx_device_region (install_region_id),
  KEY idx_device_org (org_id),
  KEY idx_device_type (device_type),
  CONSTRAINT fk_device_region FOREIGN KEY (install_region_id) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_device_person FOREIGN KEY (install_person_id) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_device_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_device_type CHECK (device_type IN ('SENSOR','CAMERA','ALARM')),
  CONSTRAINT ck_device_warranty CHECK (warranty_until IS NULL OR purchased_at IS NULL
                                       OR warranty_until >= purchased_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='核心-设备资产档案（唯一标识为设备编号）';

-- -----------------------------------------------------------------------------
-- 5. 传感器（独立业务编号；与设备 1:0..1）
--    ★ 约束技巧：复合外键 (device_id, device_type) → core_device 保证传感器行的
--      子类型判别列与所挂设备一致，因此不可能把传感器挂到"预警器"上，
--      且设备挂上传感器后也不能被改成其他类型（ON UPDATE RESTRICT）。纯声明式，无需触发器。
--    ★ 业务规则：摄像头（CAMERA）只能承载 IMAGE 监测；传感器（SENSOR）可承载温湿度/土壤/图像。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS core_sensor (
  sensor_id   BIGINT      NOT NULL                    COMMENT '传感器ID（雪花）',
  sensor_code VARCHAR(32) NOT NULL                    COMMENT '传感器编号（业务唯一）',
  device_id   BIGINT      NOT NULL                    COMMENT '所属设备（联系列，1:1）',
  device_type VARCHAR(8)  NOT NULL DEFAULT 'SENSOR'   COMMENT '子类型判别列，须与设备类型一致（SENSOR/CAMERA）',
  metric_type VARCHAR(16) NOT NULL                    COMMENT '监测类型：TEMP/HUMIDITY/IMAGE/SOIL',
  protocol    VARCHAR(16) NULL                        COMMENT '通信协议：MQTT/HTTP/MODBUS',
  range_min   DECIMAL(10,2) NULL                      COMMENT '量程下限',
  range_max   DECIMAL(10,2) NULL                      COMMENT '量程上限',
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP                     COMMENT '创建时间(UTC)',
  updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (sensor_id),
  UNIQUE KEY uk_sensor_code (sensor_code),
  UNIQUE KEY uk_sensor_device (device_id)             COMMENT '一台设备至多一个传感器（1:0..1）',
  KEY idx_sensor_device_type (device_id, device_type) COMMENT '复合外键所需索引',
  KEY idx_sensor_metric (metric_type),
  CONSTRAINT fk_sensor_device FOREIGN KEY (device_id, device_type)
    REFERENCES core_device (device_id, device_type)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_sensor_subtype  CHECK (device_type IN ('SENSOR','CAMERA')),
  CONSTRAINT ck_sensor_metric   CHECK (metric_type IN ('TEMP','HUMIDITY','IMAGE','SOIL')),
  CONSTRAINT ck_sensor_camera   CHECK (device_type <> 'CAMERA' OR metric_type = 'IMAGE'),
  CONSTRAINT ck_sensor_protocol CHECK (protocol IS NULL OR protocol IN ('MQTT','HTTP','MODBUS')),
  CONSTRAINT ck_sensor_range    CHECK (range_max IS NULL OR range_min IS NULL OR range_max > range_min)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='核心-传感器（监测能力；部署区域统一由所挂设备的部署史表达）';

-- -----------------------------------------------------------------------------
-- 6. 设备部署历史（时态关系：同一设备同一时刻至多一条开区间）
--    半开区间约定 [start_at, end_at)；end_at = 下一段的 start_at
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS core_device_deployment (
  deploy_id  BIGINT       NOT NULL                    COMMENT '部署记录ID（雪花）',
  device_id  BIGINT       NOT NULL                    COMMENT '设备',
  region_id  BIGINT       NOT NULL                    COMMENT '部署区域',
  start_at   DATETIME     NOT NULL                    COMMENT '生效时间(UTC)，闭端',
  end_at     DATETIME     NULL                        COMMENT '失效时间(UTC)，开端；NULL表示仍在位',
  changed_by BIGINT       NULL                        COMMENT '操作人',
  remark     VARCHAR(255) NULL                        COMMENT '变更说明',
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间(UTC)',
  open_flag  TINYINT GENERATED ALWAYS AS (IF(end_at IS NULL, 1, NULL)) STORED
             COMMENT '生成列：在任=1，已结束=NULL（利用唯一索引允许多个NULL实现"部分唯一"）',
  PRIMARY KEY (deploy_id),
  UNIQUE KEY uk_dep_open (device_id, open_flag)       COMMENT '同一设备至多一条在任部署',
  KEY idx_dep_device_time (device_id, start_at, end_at),
  KEY idx_dep_region_time (region_id, start_at, end_at),
  CONSTRAINT fk_dep_device FOREIGN KEY (device_id) REFERENCES core_device (device_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_dep_region FOREIGN KEY (region_id) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_dep_person FOREIGN KEY (changed_by) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_dep_interval CHECK (end_at IS NULL OR end_at > start_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='核心-设备部署历史（换区轨迹；当前部署由视图导出）';

-- -----------------------------------------------------------------------------
-- 7. 区域负责人（M:N 时态关系：一区域多人、一人多区域）
--    约束：同(区域,人,职责)同时只能一条在任；同一区域同时至多一个 PRIMARY
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS core_region_owner (
  assign_id  BIGINT       NOT NULL                    COMMENT '任命记录ID（雪花）',
  region_id  BIGINT       NOT NULL                    COMMENT '区域',
  person_id  BIGINT       NOT NULL                    COMMENT '负责人',
  duty_type  VARCHAR(8)   NOT NULL                    COMMENT '职责：PRIMARY主责/DEPUTY协管/RANGER护林员',
  start_at   DATETIME     NOT NULL                    COMMENT '任期开始(UTC)，闭端',
  end_at     DATETIME     NULL                        COMMENT '任期结束(UTC)，开端；NULL表示在任',
  assigned_by BIGINT      NULL                        COMMENT '任命人',
  remark     VARCHAR(255) NULL                        COMMENT '说明',
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间(UTC)',
  open_flag  TINYINT GENERATED ALWAYS AS (IF(end_at IS NULL, 1, NULL)) STORED
             COMMENT '生成列：在任=1',
  primary_open_flag TINYINT GENERATED ALWAYS AS (
             IF(end_at IS NULL AND duty_type = 'PRIMARY', 1, NULL)) STORED
             COMMENT '生成列：在任且为主责=1，用于保证每区域至多一个主责',
  PRIMARY KEY (assign_id),
  UNIQUE KEY uk_ro_open (region_id, person_id, duty_type, open_flag)
             COMMENT '同一人同一区域同一职责至多一条在任记录',
  UNIQUE KEY uk_ro_primary (region_id, primary_open_flag)
             COMMENT '同一区域同时至多一个主责（交接期不允许两个主责）',
  KEY idx_ro_region_time (region_id, start_at, end_at),
  KEY idx_ro_person_time (person_id, start_at, end_at),
  CONSTRAINT fk_ro_region FOREIGN KEY (region_id) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_ro_person FOREIGN KEY (person_id) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_ro_assigner FOREIGN KEY (assigned_by) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_ro_duty     CHECK (duty_type IN ('PRIMARY','DEPUTY','RANGER')),
  CONSTRAINT ck_ro_interval CHECK (end_at IS NULL OR end_at > start_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='核心-区域负责人任期（M:N 时态关系；一人可多地、一地可多人）';

-- -----------------------------------------------------------------------------
-- 8. 业务编号序列（行锁取号，避免并发重号）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_sequence (
  seq_name   VARCHAR(64) NOT NULL                    COMMENT '序列名，如 REG/DEV/SEN',
  next_val   BIGINT      NOT NULL DEFAULT 1          COMMENT '下一个可用值',
  updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (seq_name),
  CONSTRAINT ck_seq_val CHECK (next_val > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='平台-业务编号序列';

-- -----------------------------------------------------------------------------
-- 9. 角色（RBAC 三角色表之一）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS platform_role (
  role_id     BIGINT      NOT NULL                    COMMENT '角色ID',
  role_code   VARCHAR(32) NOT NULL                    COMMENT '角色编码（唯一）',
  role_name   VARCHAR(32) NOT NULL                    COMMENT '角色名称',
  description VARCHAR(255) NULL                       COMMENT '说明',
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间(UTC)',
  PRIMARY KEY (role_id),
  UNIQUE KEY uk_role_code (role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='平台-角色（决定"能做什么"）';

-- -----------------------------------------------------------------------------
-- 10. 账号（登录主体；一个账号可挂多个角色）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS platform_account (
  account_id    BIGINT       NOT NULL                 COMMENT '账号ID',
  account_name  VARCHAR(64)  NOT NULL                 COMMENT '登录名（唯一）',
  password_hash VARCHAR(160) NOT NULL                 COMMENT '口令哈希，格式 sha256$<salt>$<hex> 或 bcrypt',
  person_id     BIGINT       NULL                     COMMENT '绑定业务人员（公众账号可为空）',
  org_id        BIGINT       NOT NULL                 COMMENT '所属组织（决定数据范围）',
  fail_count    INT          NOT NULL DEFAULT 0       COMMENT '连续登录失败次数',
  locked_until  DATETIME     NULL                     COMMENT '锁定截止时间(UTC)',
  last_login_at DATETIME     NULL                     COMMENT '最近登录时间(UTC)',
  is_active     TINYINT(1)   NOT NULL DEFAULT 1       COMMENT '是否启用',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP                     COMMENT '创建时间(UTC)',
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (account_id),
  UNIQUE KEY uk_account_name (account_name),
  KEY idx_account_org (org_id),
  CONSTRAINT fk_account_person FOREIGN KEY (person_id) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_account_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_account_fail CHECK (fail_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='平台-登录账号（角色决定功能权限，组织决定数据权限）';

-- -----------------------------------------------------------------------------
-- 11. 账号-角色（M:N：一个账号可拥有多个角色）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS platform_account_role (
  account_id BIGINT   NOT NULL                        COMMENT '账号',
  role_id    BIGINT   NOT NULL                        COMMENT '角色',
  granted_by BIGINT   NULL                            COMMENT '授权人',
  granted_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '授权时间(UTC)',
  PRIMARY KEY (account_id, role_id),
  KEY idx_ar_role (role_id),
  CONSTRAINT fk_ar_account FOREIGN KEY (account_id) REFERENCES platform_account (account_id)
    ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT fk_ar_role FOREIGN KEY (role_id) REFERENCES platform_role (role_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='平台-账号角色关联（多对多）';

-- -----------------------------------------------------------------------------
-- 12. 审计日志（append-only；由触发器或拦截器写入）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS platform_audit_log (
  audit_id     BIGINT       NOT NULL                  COMMENT '审计ID（雪花）',
  table_name   VARCHAR(64)  NOT NULL                  COMMENT '被操作的表',
  row_pk       VARCHAR(64)  NOT NULL                  COMMENT '被操作行的主键值',
  action       VARCHAR(8)   NOT NULL                  COMMENT '动作：INSERT/UPDATE/DELETE',
  before_json  JSON         NULL                      COMMENT '变更前快照（脱敏后）',
  after_json   JSON         NULL                      COMMENT '变更后快照（脱敏后）',
  operator_id  BIGINT       NULL                      COMMENT '操作账号',
  operator_org BIGINT       NULL                      COMMENT '操作账号所属组织',
  trace_id     VARCHAR(64)  NULL                      COMMENT '全链路追踪ID',
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间(UTC)',
  PRIMARY KEY (audit_id),
  KEY idx_audit_target (table_name, row_pk),
  KEY idx_audit_time (created_at),
  KEY idx_audit_operator (operator_id),
  CONSTRAINT ck_audit_action CHECK (action IN ('INSERT','UPDATE','DELETE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='平台-审计日志（只增不改，监管角色查询）';

-- =============================================================================
-- 视图：把"当前状态"从历史表中导出，避免冗余列与双写
-- =============================================================================

-- v_device_current_deploy：设备当前部署（每设备至多一行，依赖 uk_dep_open）
CREATE OR REPLACE VIEW v_device_current_deploy AS
SELECT d.deploy_id, d.device_id, d.region_id, d.start_at, d.changed_by
FROM core_device_deployment d
WHERE d.end_at IS NULL;

-- v_region_current_owner：区域当前负责人（一区域可多行：1 主责 + N 协管）
CREATE OR REPLACE VIEW v_region_current_owner AS
SELECT o.assign_id, o.region_id, o.person_id, o.duty_type, o.start_at
FROM core_region_owner o
WHERE o.end_at IS NULL;

-- v_person_current_regions：人员当前负责的区域（一人可多地）
CREATE OR REPLACE VIEW v_person_current_regions AS
SELECT o.person_id, o.region_id, o.duty_type, o.start_at
FROM core_region_owner o
WHERE o.end_at IS NULL;

-- v_sensor_region：传感器当前所在区域（由所挂设备的部署史推导，传感器表不重复存区域）
CREATE OR REPLACE VIEW v_sensor_region AS
SELECT s.sensor_id, s.sensor_code, s.device_id, s.metric_type,
       cd.region_id, cd.start_at AS deployed_at
FROM core_sensor s
JOIN v_device_current_deploy cd ON cd.device_id = s.device_id;

-- =============================================================================
-- 本文件结束。后续迁移从 V010 起按域分配号段，勿在本文件追加内容。
-- =============================================================================
