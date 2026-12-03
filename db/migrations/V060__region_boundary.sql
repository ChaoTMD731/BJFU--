-- =============================================================================
-- V060 片区边界（时态 + 空间索引）
-- -----------------------------------------------------------------------------
-- 设计说明（重要）：
--   1) 坐标按标准 GeoJSON 顺序 (经度, 纬度) 存储，几何列使用 SRID 0（平面）。
--      为什么不用 SRID 4326：MySQL 对 4326 强制轴序 (纬度, 经度)，
--      直接存 (lon, lat) 会报 "Latitude 115.79 out of range"；
--      若改用 (lat, lon) 存储，则 ST_AsGeoJSON 默认又按轴序输出，前后端都要交换坐标。
--      用 SRID 0 保持 (lon, lat) 直观且 ST_AsGeoJSON 直接输出标准 GeoJSON。
--      代价：SRID 0 下 ST_Area/ST_Distance 按平面度计算，不用于地理量算；
--      面积等地理量由应用层或预计算字段承担。
--   2) 两级边界用 layer 区分：RESERVE（保护区总体）/ SUBRESERVE（子片区），
--      不另开接口/表。
--   3) 时态：valid_from/valid_end 半开区间；valid_end IS NULL 表示当前有效。
--   4) 幂等：CREATE TABLE IF NOT EXISTS + 种子用 ON DUPLICATE KEY。
-- =============================================================================

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS core_region_boundary (
  region_id        BIGINT       NOT NULL                  COMMENT '片区（外键→core_region）',
  boundary_version VARCHAR(16)  NOT NULL                  COMMENT '边界版本，如 v1 / 2026-12',
  layer            VARCHAR(16)  NOT NULL DEFAULT 'SUBRESERVE' COMMENT '层级：RESERVE 保护区总体 / SUBRESERVE 子片区',
  boundary         GEOMETRY     NOT NULL                  COMMENT '几何（Polygon/MultiPolygon，坐标顺序 经度,纬度）',
  boundary_source  VARCHAR(16)  NOT NULL                  COMMENT '来源：OFFICIAL 官方 / OSM / SCHEMATIC 示意',
  precision_m      DECIMAL(6,1) NULL                      COMMENT '边界精度（米），示意数据给 500',
  valid_from       DATETIME     NOT NULL                  COMMENT '生效时间(UTC，含)',
  valid_end        DATETIME     NULL                      COMMENT '失效时间(UTC，不含)；NULL 表示当前有效',
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间(UTC)',
  PRIMARY KEY (region_id, boundary_version),
  SPATIAL INDEX sp_region_boundary (boundary)             COMMENT '空间索引：支持 intersects/contains 类查询',
  CONSTRAINT fk_rb_region FOREIGN KEY (region_id) REFERENCES core_region (region_id)
    ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_rb_layer  CHECK (layer IN ('RESERVE','SUBRESERVE')),
  CONSTRAINT ck_rb_source CHECK (boundary_source IN ('OFFICIAL','OSM','SCHEMATIC')),
  CONSTRAINT ck_rb_valid  CHECK (valid_end IS NULL OR valid_end > valid_from)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='片区边界（时态 + 空间索引；坐标为 WGS84 经度/纬度，SRID 0 保持标准 GeoJSON 轴序）';

-- 当前有效边界（每个片区一条）
CREATE OR REPLACE VIEW v_region_boundary_current AS
SELECT b.region_id,
       b.boundary_version,
       b.layer,
       b.boundary_source,
       b.precision_m,
       b.valid_from,
       b.valid_end,
       ST_AsGeoJSON(b.boundary) AS geojson
FROM core_region_boundary b
WHERE b.valid_end IS NULL;

-- =============================================================================
-- V060 结束。V060–V069 只增不改。
-- =============================================================================
