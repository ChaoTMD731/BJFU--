-- 环境监测数据契约 v1.0，见 docs/db/环境监测数据契约.md。

CREATE TABLE IF NOT EXISTS env_monitor_data (
  data_id      BIGINT        NOT NULL COMMENT '数据ID（雪花）',
  sensor_id    BIGINT        NOT NULL COMMENT '传感器（外键→core_sensor）',
  region_id    BIGINT        NOT NULL COMMENT '采集时所在区域（快照，见 §3）',
  collect_at   DATETIME      NOT NULL COMMENT '采集时间（UTC，整点）',
  metric_value DECIMAL(10,2) NOT NULL COMMENT '监测值，单位由 metric_type 决定（见 §4）',
  data_status  VARCHAR(8)    NOT NULL DEFAULT 'VALID' COMMENT 'VALID/INVALID',
  source_type  VARCHAR(16)   NOT NULL DEFAULT 'REAL_DEVICE' COMMENT '数据来源类型（见 §5）',
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间(UTC)',
  PRIMARY KEY (data_id),
  UNIQUE KEY uk_md_sensor_time (sensor_id, collect_at),
  KEY idx_md_region_time (region_id, collect_at),
  KEY idx_md_metric_time (collect_at),
  CONSTRAINT fk_md_sensor FOREIGN KEY (sensor_id) REFERENCES core_sensor (sensor_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_md_region FOREIGN KEY (region_id) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_md_status  CHECK (data_status IN ('VALID','INVALID')),
  CONSTRAINT ck_md_source  CHECK (source_type IN ('REAL_DEVICE','REANALYSIS','SIMULATED','MANUAL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='环境监测数据（事实表，append-only；上下文快照见 region_id）';
