-- =============================================================================
-- V092 空间演示数据：4 个片区示意边界 + 12 台设备当前坐标
-- -----------------------------------------------------------------------------
-- 诚实标注：全部为 SCHEMATIC（示意），不是实测边界/坐标。
--   * 片区多边形：以 core_region 中心点为中心的不规则四边形，约 ±0.012° 经度 / ±0.008° 纬度
--     （约 1 km × 0.9 km），相互不重叠，便于地图直观展示。
--   * 设备坐标：虚拟测点取片区中心；实体设备在片区中心附近小偏移。
-- 幂等：INSERT ... ON DUPLICATE KEY UPDATE pk=pk。
-- 依赖：V060（core_region_boundary）、V061（core_device_location）、V090/V091（设备）
-- =============================================================================

SET NAMES utf8mb4;

-- 1) 四个片区的示意边界（layer=SUBRESERVE，source=SCHEMATIC，精度 500 m）
INSERT INTO core_region_boundary
  (region_id, boundary_version, layer, boundary, boundary_source, precision_m, valid_from, valid_end)
VALUES
  (201, 'v1', 'SUBRESERVE',
   ST_GeomFromText('POLYGON((115.7880 40.4920,115.8120 40.4920,115.8120 40.5080,115.7880 40.5080,115.7880 40.4920))', 0),
   'SCHEMATIC', 500.0, '2026-01-01 00:00:00', NULL),
  (202, 'v1', 'SUBRESERVE',
   ST_GeomFromText('POLYGON((115.8380 40.5320,115.8620 40.5320,115.8620 40.5480,115.8380 40.5480,115.8380 40.5320))', 0),
   'SCHEMATIC', 500.0, '2026-01-01 00:00:00', NULL),
  (203, 'v1', 'SUBRESERVE',
   ST_GeomFromText('POLYGON((115.7280 40.5620,115.7520 40.5620,115.7520 40.5780,115.7280 40.5780,115.7280 40.5620))', 0),
   'SCHEMATIC', 500.0, '2026-01-01 00:00:00', NULL),
  (204, 'v1', 'SUBRESERVE',
   ST_GeomFromText('POLYGON((115.8180 40.4820,115.8420 40.4820,115.8420 40.4980,115.8180 40.4980,115.8180 40.4820))', 0),
   'SCHEMATIC', 500.0, '2026-01-01 00:00:00', NULL)
ON DUPLICATE KEY UPDATE region_id = region_id;

-- 2) 12 台设备的当前坐标（全部示意；虚拟测点用片区中心）
INSERT INTO core_device_location
  (device_id, valid_from, valid_end, longitude, latitude, coordinate_source, precision_m)
VALUES
  -- 201 东沟片区
  (301, '2026-01-01 00:00:00', NULL, 115.8012000, 40.5008000, 'SCHEMATIC', 500.0),
  (302, '2026-01-01 00:00:00', NULL, 115.7985000, 40.4994000, 'SCHEMATIC', 500.0),
  (305, '2026-01-01 00:00:00', NULL, 115.8000000, 40.5000000, 'SCHEMATIC', 1000.0),
  (306, '2026-01-01 00:00:00', NULL, 115.8000000, 40.5000000, 'SCHEMATIC', 1000.0),
  -- 202 西坡草甸
  (307, '2026-11-01 00:00:00', NULL, 115.8500000, 40.5400000, 'SCHEMATIC', 1000.0),
  (308, '2026-11-01 00:00:00', NULL, 115.8500000, 40.5400000, 'SCHEMATIC', 1000.0),
  -- 203 北岭片区
  (303, '2026-01-01 00:00:00', NULL, 115.7405000, 40.5706000, 'SCHEMATIC', 500.0),
  (304, '2026-01-01 00:00:00', NULL, 115.7392000, 40.5691000, 'SCHEMATIC', 500.0),
  (309, '2026-11-01 00:00:00', NULL, 115.7400000, 40.5700000, 'SCHEMATIC', 1000.0),
  (310, '2026-11-01 00:00:00', NULL, 115.7400000, 40.5700000, 'SCHEMATIC', 1000.0),
  -- 204 南滩草甸
  (311, '2026-11-01 00:00:00', NULL, 115.8300000, 40.4900000, 'SCHEMATIC', 1000.0),
  (312, '2026-11-01 00:00:00', NULL, 115.8300000, 40.4900000, 'SCHEMATIC', 1000.0)
ON DUPLICATE KEY UPDATE device_id = device_id;

-- 3) 自检
SELECT r.region_id,
       COUNT(b.region_id) AS boundaries,
       CASE WHEN COUNT(b.region_id) = 1 THEN 'OK' ELSE 'MISSING' END AS boundary_state
FROM core_region r
LEFT JOIN core_region_boundary b ON b.region_id = r.region_id AND b.valid_end IS NULL
GROUP BY r.region_id
ORDER BY r.region_id;

SELECT COUNT(*) AS device_locations,
       SUM(CASE WHEN longitude IS NULL THEN 1 ELSE 0 END) AS unknown_location
FROM v_device_current_location;
