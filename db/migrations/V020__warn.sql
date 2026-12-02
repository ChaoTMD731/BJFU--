-- =============================================================================
-- V020 灾害预警域：预警规则 + 结构化条件 + 预警记录 + 通知 + 公众反馈
-- 契约：docs/db/灾害预警-契约.md
-- 归属：成员3（张珂铭）　号段：V020–V029　日志 NN：40–59
-- 说明：
--   1) 只读引用 core_org / core_region / core_person / core_region_owner，
--      以及 env_monitor_data 的取值语义；不复制、不修改任何 core_* / env 表。
--   2) 裁决 #9：触发条件必须结构化（warn_rule_condition），禁止把
--      "温度≥38 且 湿度≤20" 塞进一个 VARCHAR。
--   3) 裁决 #10：公众反馈归 warn 域，public_report 为公众角色唯一写入口。
--   4) 预警记录与规则、区域强关联（外键 RESTRICT）；规则只做 is_active 停用，不物理删，
--      因此历史预警永远能追溯到它的规则——这是 RESTRICT 而非 CASCADE 的原因。
--   5) 去重窗口固定 1 小时（UTC 整点桶），由生成列 + 唯一索引保证，见 §3 注释。
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 预警规则（主表）
--    一条规则 = 一个灾害类型 + 一个预警级别 + 一组条件（明细见 warn_rule_condition）。
--    同一灾害类型可挂多条梯度规则（如 38℃→一般，42℃→严重），靠 warn_level 区分。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS warn_rule (
  rule_id       BIGINT       NOT NULL                    COMMENT '规则ID（雪花）',
  rule_code     VARCHAR(32)  NOT NULL                    COMMENT '规则编号（业务唯一，WRN-R-yyyyMMdd-00001）',
  rule_name     VARCHAR(64)  NOT NULL                    COMMENT '规则名称，如"高温低湿火险"',
  org_id        BIGINT       NOT NULL                    COMMENT '数据归属组织（服务端注入，前端传入一律忽略）',
  hazard_type   VARCHAR(16)  NOT NULL                    COMMENT '灾害类型：FIRE 火灾 / DROUGHT 旱情 / PEST 病虫害',
  warn_level    VARCHAR(16)  NOT NULL                    COMMENT '预警级别：GENERAL 一般 / MODERATE 较重 / SEVERE 严重 / CRITICAL 特别严重',
  is_active     TINYINT(1)   NOT NULL DEFAULT 1          COMMENT '启用开关：1 启用 / 0 停用（停用后不再触发新预警，历史记录不受影响）',
  description   VARCHAR(255) NULL                        COMMENT '规则说明（自然语言，仅供人读；机器判定只认条件表）',
  created_by    BIGINT       NULL                        COMMENT '创建人（外键→core_person）',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间(UTC)',
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间(UTC)',
  PRIMARY KEY (rule_id),
  UNIQUE KEY uk_rule_code (rule_code),
  KEY idx_rule_org_active (org_id, is_active)            COMMENT '按组织取启用规则',
  KEY idx_rule_hazard_level (hazard_type, warn_level)    COMMENT '按类型+级别筛选',
  CONSTRAINT fk_rule_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_rule_creator FOREIGN KEY (created_by) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_rule_hazard CHECK (hazard_type IN ('FIRE','DROUGHT','PEST')),
  CONSTRAINT ck_rule_level  CHECK (warn_level IN ('GENERAL','MODERATE','SEVERE','CRITICAL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='预警规则（裁决#9：条件结构化，明细见 warn_rule_condition）';

-- -----------------------------------------------------------------------------
-- 2. 规则触发条件（结构化明细）
--    一行 = 一个可机器比对的原子条件：指标 比较符 阈值 单位。
--    多行之间按 logic_op 组合，默认全部 AND（"温度≥38 且 湿度≤20" = 两行）。
--    数量级：20 条规则 × 2–3 个条件 ≈ 60 行，不分区。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS warn_rule_condition (
  condition_id    BIGINT        NOT NULL                  COMMENT '条件ID（雪花）',
  rule_id         BIGINT        NOT NULL                  COMMENT '所属规则（外键→warn_rule）',
  seq_no          TINYINT       NOT NULL                  COMMENT '条件序号（同一规则内唯一，从 1 开始）',
  metric_type     VARCHAR(16)   NOT NULL                  COMMENT '监测指标：TEMP 温度 / HUMIDITY 湿度 / SOIL 土壤墒情',
  comparator      VARCHAR(4)    NOT NULL                  COMMENT '比较符：GE ≥ / GT > / LE ≤ / LT < / EQ =',
  threshold_value DECIMAL(10,2) NOT NULL                  COMMENT '阈值（数值）',
  unit            VARCHAR(8)    NOT NULL                  COMMENT '单位：℃ / % / m³·m⁻³',
  logic_op        VARCHAR(4)    NOT NULL DEFAULT 'AND'    COMMENT '与前一条件的连接：AND / OR（seq_no=1 时无意义）',
  created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间(UTC)',
  PRIMARY KEY (condition_id),
  UNIQUE KEY uk_cond_rule_seq (rule_id, seq_no)           COMMENT '同一规则内条件序号唯一，防重复录入',
  KEY idx_cond_rule (rule_id),
  CONSTRAINT fk_cond_rule FOREIGN KEY (rule_id) REFERENCES warn_rule (rule_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_cond_metric CHECK (metric_type IN ('TEMP','HUMIDITY','SOIL')),
  CONSTRAINT ck_cond_cmp    CHECK (comparator IN ('GE','GT','LE','LT','EQ')),
  CONSTRAINT ck_cond_logic  CHECK (logic_op IN ('AND','OR')),
  CONSTRAINT ck_cond_seq    CHECK (seq_no BETWEEN 1 AND 20)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='规则触发条件（原子条件，机器可比对；禁止自然语言字符串）';

-- -----------------------------------------------------------------------------
-- 3. 预警记录（事实表，append-only）
--    ★ 去重设计（任务坑 #2）：
--      dedup_bucket = FLOOR(UNIX_TIMESTAMP(triggered_at) / 3600)  —— UTC 整点小时桶
--      UNIQUE (rule_id, region_id, dedup_bucket)
--      ⇒ 同一规则 + 同一区域 + 同一小时，最多产生一条预警。
--      为什么用生成列而不是触发器查重：唯一索引由存储引擎保证，并发下也不会漏
--      （"先查后插"在并发下存在竞态，两个事务可能同时查到 0 行）。这是声明式约束，
--      比触发器更快且不会死锁。
--      为什么窗口是 1 小时：与 env_monitor_data 的小时级采样对齐；更长的窗口
--      （如"24 小时内不重复"）需按 (rule_id, region_id, day_bucket) 另加索引，见契约 §6。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS warn_record (
  warn_id          BIGINT       NOT NULL                   COMMENT '预警ID（雪花）',
  warn_code        VARCHAR(32)  NOT NULL                   COMMENT '预警编号（业务唯一，WRN-yyyyMMdd-00001）',
  rule_id          BIGINT       NOT NULL                   COMMENT '触发规则（外键→warn_rule，RESTRICT：规则不可物理删）',
  region_id        BIGINT       NOT NULL                   COMMENT '涉及区域（外键→core_region）',
  org_id           BIGINT       NOT NULL                   COMMENT '数据归属组织，必须与 region.org_id 一致（触发器校验）',
  triggered_at     DATETIME     NOT NULL                   COMMENT '触发时刻(UTC)，取触发它的监测数据时间',
  hazard_type      VARCHAR(16)  NOT NULL                   COMMENT '灾害类型快照（触发器从规则回填，业务代码不得手填）',
  warn_level       VARCHAR(16)  NOT NULL                   COMMENT '预警级别快照（触发器从规则回填）',
  trigger_snapshot JSON         NULL                       COMMENT '触发时的实测值快照 {"TEMP":39.2,"HUMIDITY":18.0}（冗余固化，理由见契约 §5）',
  content          VARCHAR(500) NOT NULL                   COMMENT '预警内容（面向人的描述）',
  handle_status    VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '处理状态：PENDING 未处理 / PROCESSING 处理中 / CLOSED 已结案',
  handler_id       BIGINT       NULL                       COMMENT '处理人（外键→core_person；必须为触发时刻该区域负责人之一，见 §5 触发器）',
  handled_at       DATETIME     NULL                       COMMENT '处理时间(UTC)',
  handle_result    VARCHAR(255) NULL                       COMMENT '处理结果',
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间(UTC)',
  dedup_bucket     VARCHAR(10) GENERATED ALWAYS AS (DATE_FORMAT(triggered_at, '%Y%m%d%H')) STORED
                   COMMENT '去重桶：UTC 整点小时（生成列，勿手填）',
  PRIMARY KEY (warn_id),
  UNIQUE KEY uk_warn_code (warn_code),
  UNIQUE KEY uk_warn_dedup (rule_id, region_id, dedup_bucket) COMMENT '★ 同规则+同区域+同小时最多一条（并发安全的去重）',
  KEY idx_warn_region_time (region_id, triggered_at)        COMMENT '按区域查历史预警',
  KEY idx_warn_status_time (handle_status, triggered_at)    COMMENT '未结案预警清单',
  KEY idx_warn_rule_time (rule_id, triggered_at)            COMMENT '按规则回溯触发情况',
  KEY idx_warn_handler (handler_id, handled_at)             COMMENT '按处理人统计工作量',
  CONSTRAINT fk_warn_rule FOREIGN KEY (rule_id) REFERENCES warn_rule (rule_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_warn_region FOREIGN KEY (region_id) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_warn_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_warn_handler FOREIGN KEY (handler_id) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_warn_hazard CHECK (hazard_type IN ('FIRE','DROUGHT','PEST')),
  CONSTRAINT ck_warn_level  CHECK (warn_level IN ('GENERAL','MODERATE','SEVERE','CRITICAL')),
  CONSTRAINT ck_warn_status CHECK (handle_status IN ('PENDING','PROCESSING','CLOSED')),
  -- 状态自洽：未处理必须无处理人/无处理时间；处理中与已结案必须有处理人
  CONSTRAINT ck_warn_handle CHECK (
    (handle_status = 'PENDING'    AND handler_id IS NULL AND handled_at IS NULL)
 OR (handle_status IN ('PROCESSING','CLOSED') AND handler_id IS NOT NULL)),
  -- 已结案必须有处理结果；处理时间不得早于触发时间
  CONSTRAINT ck_warn_result CHECK (handle_status <> 'CLOSED' OR handle_result IS NOT NULL),
  CONSTRAINT ck_warn_time   CHECK (handled_at IS NULL OR handled_at >= triggered_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='预警记录（事实表，append-only；同规则+同区域+同小时唯一）';

-- -----------------------------------------------------------------------------
-- 4. 通知记录
--    ★ 幂等设计（任务坑 #3）：UNIQUE (warn_id, person_id, channel)
--      同一条预警对同一个人同一种渠道只发一次；重跑触发器/重试任务不会重复轰炸。
--    通知对象 = 触发时刻该区域的负责人集合（as-of 查询 core_region_owner），
--    由 §7 的 AFTER INSERT 触发器批量生成。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS warn_notification (
  notify_id   BIGINT      NOT NULL                       COMMENT '通知ID（触发器生成）',
  warn_id     BIGINT      NOT NULL                       COMMENT '预警（外键→warn_record）',
  person_id   BIGINT      NOT NULL                       COMMENT '接收人（外键→core_person；触发时刻该区域负责人）',
  channel     VARCHAR(8)  NOT NULL                       COMMENT '通知方式：SMS 短信 / SYSTEM 系统消息',
  recv_status VARCHAR(8)  NOT NULL DEFAULT 'PENDING'     COMMENT '接收状态：PENDING 待发送 / SENT 已发送 / ACKED 已确认 / FAILED 发送失败',
  sent_at     DATETIME    NULL                           COMMENT '发送时间(UTC)',
  ack_at      DATETIME    NULL                           COMMENT '确认时间(UTC)',
  retry_count TINYINT     NOT NULL DEFAULT 0             COMMENT '重试次数',
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间(UTC)',
  PRIMARY KEY (notify_id),
  UNIQUE KEY uk_notify_once (warn_id, person_id, channel) COMMENT '★ 幂等键：同一预警+同一人+同一渠道只发一次',
  KEY idx_notify_person (person_id, created_at)           COMMENT '按人查收件箱',
  KEY idx_notify_status (recv_status, created_at)         COMMENT '待发送/失败重投队列',
  CONSTRAINT fk_notify_warn FOREIGN KEY (warn_id) REFERENCES warn_record (warn_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_notify_person FOREIGN KEY (person_id) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_notify_channel CHECK (channel IN ('SMS','SYSTEM')),
  CONSTRAINT ck_notify_status  CHECK (recv_status IN ('PENDING','SENT','ACKED','FAILED')),
  CONSTRAINT ck_notify_time    CHECK (sent_at IS NULL OR sent_at >= created_at - INTERVAL 1 DAY),
  CONSTRAINT ck_notify_ack     CHECK (ack_at IS NULL OR (sent_at IS NOT NULL AND ack_at >= sent_at))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='预警通知（幂等键 warn_id+person_id+channel）';

-- -----------------------------------------------------------------------------
-- 5. 公众异常反馈（裁决 #10：归 warn 域）
--    公众角色唯一的写操作。可无账号（reporter_name/phone 允许为空 = 匿名）。
--    采纳后可转办为预警（converted_warn_id），也可能直接驳回。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public_report (
  report_id       BIGINT        NOT NULL                  COMMENT '反馈ID（雪花）',
  report_code     VARCHAR(32)   NOT NULL                  COMMENT '反馈编号（业务唯一，PUB-yyyyMMdd-00001）',
  org_id          BIGINT        NOT NULL                  COMMENT '数据归属组织（系统注入，不由公众填写）',
  reporter_name   VARCHAR(32)   NULL                      COMMENT '上报人姓名（可匿名，为空即匿名）',
  reporter_phone  VARCHAR(20)   NULL                      COMMENT '联系手机号（可空）',
  region_id       BIGINT        NULL                      COMMENT '所属区域（可由坐标反查；定位不到时为空）',
  longitude       DECIMAL(10,7) NULL                      COMMENT '经度 WGS84',
  latitude        DECIMAL(10,7) NULL                      COMMENT '纬度 WGS84',
  report_type     VARCHAR(16)   NOT NULL                  COMMENT '反馈类型：FIRE 火情 / PEST 病虫害 / ILLEGAL 破坏行为 / OTHER 其他',
  description     VARCHAR(500)  NOT NULL                  COMMENT '情况描述',
  photo_url       VARCHAR(255)  NULL                      COMMENT '照片地址（不落二进制）',
  report_status   VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING 待核实 / ACCEPTED 已采纳 / REJECTED 已驳回 / CONVERTED 已转办',
  converted_warn_id BIGINT      NULL                      COMMENT '转办生成的预警（外键→warn_record）',
  reviewed_by     BIGINT        NULL                      COMMENT '核实人（外键→core_person）',
  reviewed_at     DATETIME      NULL                      COMMENT '核实时间(UTC)',
  review_note     VARCHAR(255)  NULL                      COMMENT '核实意见',
  created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间(UTC)',
  PRIMARY KEY (report_id),
  UNIQUE KEY uk_report_code (report_code),
  KEY idx_pub_status_time (report_status, created_at)     COMMENT '待核实队列',
  KEY idx_pub_region (region_id, created_at)              COMMENT '按区域汇总公众反馈',
  CONSTRAINT fk_pub_org FOREIGN KEY (org_id) REFERENCES core_org (org_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_pub_region FOREIGN KEY (region_id) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_pub_warn FOREIGN KEY (converted_warn_id) REFERENCES warn_record (warn_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_pub_reviewer FOREIGN KEY (reviewed_by) REFERENCES core_person (person_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_pub_type   CHECK (report_type IN ('FIRE','PEST','ILLEGAL','OTHER')),
  CONSTRAINT ck_pub_status CHECK (report_status IN ('PENDING','ACCEPTED','REJECTED','CONVERTED')),
  CONSTRAINT ck_pub_lon    CHECK (longitude IS NULL OR longitude BETWEEN 73 AND 136),
  CONSTRAINT ck_pub_lat    CHECK (latitude  IS NULL OR latitude  BETWEEN 3 AND 54),
  CONSTRAINT ck_pub_coord  CHECK ((longitude IS NULL) = (latitude IS NULL)),
  -- 转办状态与转办目标必须同时出现
  CONSTRAINT ck_pub_convert CHECK ((report_status = 'CONVERTED') = (converted_warn_id IS NOT NULL)),
  CONSTRAINT ck_pub_review  CHECK (report_status = 'PENDING' OR reviewed_by IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='公众异常反馈（公众角色唯一写操作；可转办为预警）';

-- -----------------------------------------------------------------------------
-- 6. 触发器：预警写入前固化快照 + 校验归属与可处理性
--    递归防护：只读其它表、只写 NEW 字段，绝不回写 warn_record 本表。
-- -----------------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_warn_record_bi;
DELIMITER $$
CREATE TRIGGER trg_warn_record_bi
BEFORE INSERT ON warn_record
FOR EACH ROW
BEGIN
  DECLARE v_active   TINYINT DEFAULT NULL;
  DECLARE v_hazard   VARCHAR(16) DEFAULT NULL;
  DECLARE v_level    VARCHAR(16) DEFAULT NULL;
  DECLARE v_org_of_region BIGINT DEFAULT NULL;
  DECLARE v_owner_cnt INT DEFAULT 0;

  -- 6.1 规则必须存在且处于启用状态（停用后不允许产生新预警；历史记录不受影响）
  SELECT is_active, hazard_type, warn_level
    INTO v_active, v_hazard, v_level
    FROM warn_rule WHERE rule_id = NEW.rule_id;

  IF v_active IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '规则不存在：warn_record.rule_id 无对应 warn_rule';
  END IF;
  IF v_active = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '规则已停用（is_active=0），不允许再产生新预警';
  END IF;

  -- 6.2 灾害类型与级别由规则回填，业务代码传入的值一律忽略（防篡改）
  SET NEW.hazard_type = v_hazard;
  SET NEW.warn_level  = v_level;

  -- 6.3 组织归属必须与区域归属一致（组织隔离：写入必带归属）
  SELECT org_id INTO v_org_of_region FROM core_region WHERE region_id = NEW.region_id;
  IF v_org_of_region IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '区域不存在：warn_record.region_id 无对应 core_region';
  END IF;
  IF NEW.org_id <> v_org_of_region THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = '组织归属不一致：warn_record.org_id 必须等于 core_region.org_id';
  END IF;

  -- 6.4 触发时刻该区域必须有在任负责人，否则预警无人可处理（as-of 半开区间）
  SELECT COUNT(*) INTO v_owner_cnt
    FROM core_region_owner
   WHERE region_id = NEW.region_id
     AND start_at <= NEW.triggered_at
     AND (end_at IS NULL OR end_at > NEW.triggered_at);
  IF v_owner_cnt = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = '触发时刻该区域无在任负责人（core_region_owner as-of 查询为空），预警将无人处理';
  END IF;
END$$
DELIMITER ;

-- -----------------------------------------------------------------------------
-- 7. 触发器：预警写入后按 as-of 负责人批量生成通知（幂等）
--    ★ 任务坑 #3 的答案：通知发给"触发时刻"该区域的全部负责人，不是"现在"的负责人。
--      这里用半开区间 [start_at, end_at) 取集合，可能 1 人（仅主责）也可能多人（主责+协管）。
--      幂等靠 INSERT IGNORE + 唯一键 (warn_id, person_id, channel)，重跑不会重复发。
-- -----------------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_warn_record_ai;
DELIMITER $$
CREATE TRIGGER trg_warn_record_ai
AFTER INSERT ON warn_record
FOR EACH ROW
BEGIN
  INSERT IGNORE INTO warn_notification (notify_id, warn_id, person_id, channel, recv_status)
  SELECT UUID_SHORT(), NEW.warn_id, o.person_id, 'SYSTEM', 'PENDING'
    FROM core_region_owner o
   WHERE o.region_id = NEW.region_id
     AND o.start_at <= NEW.triggered_at
     AND (o.end_at IS NULL OR o.end_at > NEW.triggered_at);
END$$
DELIMITER ;

-- -----------------------------------------------------------------------------
-- 8. 触发器：处理人必须是"触发时刻该区域负责人之一"，并校验状态机流转
--    任务坑 #4 的答案：放在触发器（数据库层）而不是应用层——应用层可绕过，
--    而"谁有权处置这条预警"是数据完整性的一部分。
-- -----------------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_warn_record_bu;
DELIMITER $$
CREATE TRIGGER trg_warn_record_bu
BEFORE UPDATE ON warn_record
FOR EACH ROW
BEGIN
  DECLARE v_is_owner INT DEFAULT 0;

  -- 8.1 触发时刻、规则、区域不可篡改（事实不可变）
  IF NEW.triggered_at <> OLD.triggered_at
     OR NEW.rule_id <> OLD.rule_id
     OR NEW.region_id <> OLD.region_id THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = '预警事实不可变更：triggered_at / rule_id / region_id 均不允许修改';
  END IF;

  -- 8.2 状态机：PENDING→PROCESSING→CLOSED；PENDING 可直接 CLOSED（误报）；不可回退
  IF OLD.handle_status = 'CLOSED' AND NEW.handle_status <> 'CLOSED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已结案的预警不允许重新打开';
  END IF;
  IF OLD.handle_status = 'PROCESSING' AND NEW.handle_status = 'PENDING' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '处理中的预警不允许退回未处理';
  END IF;

  -- 8.3 处理人必须是触发时刻该区域的负责人之一
  IF NEW.handler_id IS NOT NULL THEN
    SELECT COUNT(*) INTO v_is_owner
      FROM core_region_owner
     WHERE region_id = NEW.region_id
       AND person_id = NEW.handler_id
       AND start_at <= NEW.triggered_at
       AND (end_at IS NULL OR end_at > NEW.triggered_at);
    IF v_is_owner = 0 THEN
      SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = '处理人非法：必须是触发时刻该区域的负责人之一（core_region_owner as-of）';
    END IF;
  END IF;
END$$
DELIMITER ;

-- -----------------------------------------------------------------------------
-- 9. 视图：启用中的规则 + 条件摘要
--    回答：值班主任——"现在有哪些规则在跑？各自判什么？"
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_warn_active_rule AS
SELECT r.rule_id,
       r.rule_code,
       r.rule_name,
       r.org_id,
       o.org_name,
       r.hazard_type,
       r.warn_level,
       r.description,
       (SELECT COUNT(*) FROM warn_rule_condition c WHERE c.rule_id = r.rule_id) AS condition_count,
       (SELECT GROUP_CONCAT(
                 CONCAT(c.metric_type,
                        CASE c.comparator WHEN 'GE' THEN '>='
                                          WHEN 'GT' THEN '>'
                                          WHEN 'LE' THEN '<='
                                          WHEN 'LT' THEN '<'
                                          ELSE '=' END,
                        c.threshold_value, c.unit)
                 ORDER BY c.seq_no SEPARATOR ' AND ')
          FROM warn_rule_condition c WHERE c.rule_id = r.rule_id) AS condition_text
  FROM warn_rule r
  LEFT JOIN core_org o ON o.org_id = r.org_id
 WHERE r.is_active = 1;

-- -----------------------------------------------------------------------------
-- 10. 视图：未结案预警清单（含区域名、规则名、挂起时长）
--     回答：值班员——"我现在要处理哪些预警？拖了多久了？"
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_warn_open_record AS
SELECT w.warn_id,
       w.warn_code,
       w.region_id,
       rg.region_name,
       rg.region_type,
       w.org_id,
       w.hazard_type,
       w.warn_level,
       w.triggered_at,
       w.handle_status,
       w.handler_id,
       p.person_name AS handler_name,
       TIMESTAMPDIFF(MINUTE, w.triggered_at, UTC_TIMESTAMP()) AS pending_minutes,
       w.content
  FROM warn_record w
  JOIN core_region rg ON rg.region_id = w.region_id
  LEFT JOIN core_person p ON p.person_id = w.handler_id
 WHERE w.handle_status <> 'CLOSED';

-- -----------------------------------------------------------------------------
-- 11. 视图：预警通知送达情况（按预警聚合）
--     回答：值班长——"这条预警到底通知到几个人？谁还没确认？"
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_warn_notify_status AS
SELECT w.warn_id,
       w.warn_code,
       w.warn_level,
       COUNT(n.notify_id)                                       AS total_notify,
       SUM(CASE WHEN n.recv_status = 'ACKED' THEN 1 ELSE 0 END)  AS acked_cnt,
       SUM(CASE WHEN n.recv_status = 'SENT'  THEN 1 ELSE 0 END)  AS sent_cnt,
       SUM(CASE WHEN n.recv_status = 'PENDING' THEN 1 ELSE 0 END) AS pending_cnt,
       SUM(CASE WHEN n.recv_status = 'FAILED' THEN 1 ELSE 0 END) AS failed_cnt,
       ROUND(100 * SUM(CASE WHEN n.recv_status = 'ACKED' THEN 1 ELSE 0 END)
             / NULLIF(COUNT(n.notify_id), 0), 1)                AS ack_rate_pct
  FROM warn_record w
  LEFT JOIN warn_notification n ON n.warn_id = w.warn_id
 GROUP BY w.warn_id, w.warn_code, w.warn_level;

-- -----------------------------------------------------------------------------
-- 12. 视图：区域预警态势（按区域聚合，供统计分析域取数）
--     回答：场长——"哪个片区风险最高？哪片还有没结案的？"
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_warn_region_summary AS
SELECT rg.region_id,
       rg.region_code,
       rg.region_name,
       rg.region_type,
       rg.org_id,
       COUNT(w.warn_id)                                             AS total_warn,
       SUM(CASE WHEN w.handle_status <> 'CLOSED' THEN 1 ELSE 0 END)  AS open_warn,
       SUM(CASE WHEN w.warn_level = 'CRITICAL' THEN 1 ELSE 0 END)    AS critical_cnt,
       MAX(w.triggered_at)                                          AS latest_triggered_at
  FROM core_region rg
  LEFT JOIN warn_record w ON w.region_id = rg.region_id
 GROUP BY rg.region_id, rg.region_code, rg.region_name, rg.region_type, rg.org_id;

-- -----------------------------------------------------------------------------
-- 13. 视图：公众反馈处理队列（待核实 + 已转办溯源）
--     回答：公众用户——"我报的线索处理到哪一步了？"
-- -----------------------------------------------------------------------------
CREATE OR REPLACE VIEW v_public_report_queue AS
SELECT r.report_id,
       r.report_code,
       r.org_id,
       r.region_id,
       rg.region_name,
       r.report_type,
       r.report_status,
       r.created_at,
       TIMESTAMPDIFF(HOUR, r.created_at, UTC_TIMESTAMP()) AS waiting_hours,
       r.reviewed_by,
       p.person_name AS reviewer_name,
       r.reviewed_at,
       r.converted_warn_id,
       w.warn_code AS converted_warn_code
  FROM public_report r
  LEFT JOIN core_region rg ON rg.region_id = r.region_id
  LEFT JOIN core_person p  ON p.person_id  = r.reviewed_by
  LEFT JOIN warn_record w  ON w.warn_id    = r.converted_warn_id;

