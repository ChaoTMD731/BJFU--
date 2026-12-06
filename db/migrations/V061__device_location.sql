-- =============================================================================
-- V061 设备坐标（时态）
-- -----------------------------------------------------------------------------
-- 为什么单独成表：坐标会随安装位置变化（设备迁移/重新安装），
-- 加到 core_device 上只保留最新值会丢历史，无法支撑"历史回放"。
-- 与 core_device_deployment 分离：位置 ≠ 归属（设备可在同一片区移动）。
-- 坐标允许为空：未知位置的设备也要能出现在目录里（前端置灰/不落点）。
-- =============================================================================

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS core_device_location (
  device_id         BIGINT       NOT NULL                  COMMENT '设备（外键→core_device）',
  valid_from        DATETIME     NOT NULL                  COMMENT '生效时间(UTC，含)',
  valid_end         DATETIME     NULL                      COMMENT '失效时间(UTC，不含)；NULL 表示当前有效',
  longitude         DECIMAL(9,6) NULL                      COMMENT '经度（可空=位置未知）',
  latitude          DECIMAL(9,6) NULL                      COMMENT '纬度（可空=位置未知）',
  coordinate_source VARCHAR(16)  NOT NULL DEFAULT 'UNKNOWN' COMMENT '来源：SURVEY 实测 / SCHEMATIC 示意 / SATELLITE 遥感 / UNKNOWN 未知',
  precision_m       DECIMAL(6,1) NULL                      COMMENT '定位精度（米）',
  created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间(UTC)',
  PRIMARY KEY (device_id, valid_from),
  KEY idx_dl_device (device_id),
  CONSTRAINT fk_dl_device FOREIGN KEY (device_id) REFERENCES core_device (device_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_dl_source CHECK (coordinate_source IN ('SURVEY','SCHEMATIC','SATELLITE','UNKNOWN')),
  CONSTRAINT ck_dl_valid  CHECK (valid_end IS NULL OR valid_end > valid_from),
  CONSTRAINT ck_dl_pair   CHECK ((longitude IS NULL AND latitude IS NULL)
                              OR (longitude BETWEEN -180 AND 180 AND latitude BETWEEN -90 AND 90))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='设备坐标（时态；位置与归属分离，允许未知位置）';

-- 当前有效坐标（每台设备一条）
CREATE OR REPLACE VIEW v_device_current_location AS
SELECT l.device_id,
       l.longitude,
       l.latitude,
       l.coordinate_source,
       l.precision_m,
       l.valid_from,
       l.valid_end
FROM core_device_location l
WHERE l.valid_end IS NULL;

-- =============================================================================
-- V061 结束。
-- =============================================================================
