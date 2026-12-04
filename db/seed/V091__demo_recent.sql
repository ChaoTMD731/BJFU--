-- =============================================================================
-- V091 演示补数（近 7 天、补齐三个空片区）
-- -----------------------------------------------------------------------------
-- 用途：让前端在「最近 24/72 小时」与「四个片区」两个维度上有内容可看。
-- 诚实标注（重要）：
--   * 数据 source_type = 'SIMULATED'，与 201 片区的 REANALYSIS 真实数据分开；
--   * 边界/坐标/设备均为演示实体（model = 'DEMO-SIM'），报告 §8 须写明；
--   * 不覆盖、不修改任何 REANALYSIS 行（唯一键 sensor_id+collect_at 天然隔离）。
-- 幂等：INSERT ... ON DUPLICATE KEY UPDATE pk=pk；重复执行不产生重复行。
-- 前置：V001（core_*）、V010（env_monitor_data）、V090（org/person/region 种子）
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 1) 三个空片区各补一台「温度 + 一台湿度」虚拟测点（6 台设备 / 6 个传感器）
--    202 西坡草甸（org 2）、203 北岭片区（org 3）、204 南滩草甸（org 3）
-- -----------------------------------------------------------------------------
INSERT INTO core_device (device_id, device_code, device_name, device_type, model,
                         purchased_at, warranty_until, install_region_id, install_person_id,
                         install_at, org_id)
VALUES
  (307, 'DEV-20261101-00007', '西坡草甸气象测点·温度（演示）', 'SENSOR', 'DEMO-SIM', NULL, NULL, 202, 102, '2026-11-01 00:00:00', 2),
  (308, 'DEV-20261101-00008', '西坡草甸气象测点·湿度（演示）', 'SENSOR', 'DEMO-SIM', NULL, NULL, 202, 102, '2026-11-01 00:00:00', 2),
  (309, 'DEV-20261101-00009', '北岭片区气象测点·温度（演示）', 'SENSOR', 'DEMO-SIM', NULL, NULL, 203, 104, '2026-11-01 00:00:00', 3),
  (310, 'DEV-20261101-00010', '北岭片区气象测点·湿度（演示）', 'SENSOR', 'DEMO-SIM', NULL, NULL, 203, 104, '2026-11-01 00:00:00', 3),
  (311, 'DEV-20261101-00011', '南滩草甸气象测点·温度（演示）', 'SENSOR', 'DEMO-SIM', NULL, NULL, 204, 104, '2026-11-01 00:00:00', 3),
  (312, 'DEV-20261101-00012', '南滩草甸气象测点·湿度（演示）', 'SENSOR', 'DEMO-SIM', NULL, NULL, 204, 104, '2026-11-01 00:00:00', 3)
ON DUPLICATE KEY UPDATE device_id = device_id;

INSERT INTO core_sensor (sensor_id, sensor_code, device_id, device_type, metric_type,
                         protocol, range_min, range_max)
VALUES
  (406, 'SEN-20261101-00006', 307, 'SENSOR', 'TEMP',     NULL, -40.00, 50.00),
  (407, 'SEN-20261101-00007', 308, 'SENSOR', 'HUMIDITY', NULL,   0.00, 100.00),
  (408, 'SEN-20261101-00008', 309, 'SENSOR', 'TEMP',     NULL, -40.00, 50.00),
  (409, 'SEN-20261101-00009', 310, 'SENSOR', 'HUMIDITY', NULL,   0.00, 100.00),
  (410, 'SEN-20261101-00010', 311, 'SENSOR', 'TEMP',     NULL, -40.00, 50.00),
  (411, 'SEN-20261101-00011', 312, 'SENSOR', 'HUMIDITY', NULL,   0.00, 100.00)
ON DUPLICATE KEY UPDATE sensor_id = sensor_id;

INSERT INTO core_device_deployment (deploy_id, device_id, region_id, start_at, end_at, changed_by, remark)
VALUES
  (508, 307, 202, '2026-11-01 00:00:00', NULL, 102, '演示测点上线（近 7 天数据）'),
  (509, 308, 202, '2026-11-01 00:00:00', NULL, 102, '演示测点上线（近 7 天数据）'),
  (510, 309, 203, '2026-11-01 00:00:00', NULL, 104, '演示测点上线（近 7 天数据）'),
  (511, 310, 203, '2026-11-01 00:00:00', NULL, 104, '演示测点上线（近 7 天数据）'),
  (512, 311, 204, '2026-11-01 00:00:00', NULL, 104, '演示测点上线（近 7 天数据）'),
  (513, 312, 204, '2026-11-01 00:00:00', NULL, 104, '演示测点上线（近 7 天数据）')
ON DUPLICATE KEY UPDATE deploy_id = deploy_id;

-- -----------------------------------------------------------------------------
-- 2) 近 7 天逐小时数据：2026-11-25 00:00 ~ 2026-12-01 23:00（UTC，共 168 小时）
--    6 个传感器 × 168 小时 = 1008 行；数值按日变化正弦 + 传感器偏置，确定性可复现。
-- -----------------------------------------------------------------------------
DROP TEMPORARY TABLE IF EXISTS tmp_hours;
CREATE TEMPORARY TABLE tmp_hours (n INT PRIMARY KEY);
INSERT INTO tmp_hours (n)
WITH RECURSIVE seq(n) AS (SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 167)
SELECT n FROM seq;

INSERT INTO env_monitor_data
  (data_id, sensor_id, region_id, collect_at, metric_value, data_status, source_type)
SELECT * FROM (
  SELECT 8000000 + (sm.sensor_id - 406) * 1000 + h.n  AS data_id,
         sm.sensor_id                                AS sensor_id,
         sm.region_id                                AS region_id,
         DATE_ADD('2026-11-25 00:00:00', INTERVAL h.n HOUR) AS collect_at,
         CASE sm.metric_type
           WHEN 'TEMP'
             THEN ROUND(3 + 9 * SIN(2 * PI() * (h.n - 9) / 24) + MOD(sm.sensor_id * 7, 5), 2)
           ELSE ROUND(GREATEST(0, LEAST(100,
                  45 - 15 * SIN(2 * PI() * (h.n - 9) / 24) + MOD(sm.sensor_id * 3, 7))), 2)
         END                                         AS metric_value,
         'VALID'                                     AS data_status,
         'SIMULATED'                                 AS source_type
  FROM tmp_hours h
  CROSS JOIN (
    SELECT s.sensor_id, d.install_region_id AS region_id, s.metric_type
    FROM core_sensor s
    JOIN core_device d ON d.device_id = s.device_id
    WHERE s.sensor_id BETWEEN 406 AND 411
  ) sm
) AS src
ON DUPLICATE KEY UPDATE env_monitor_data.data_id = env_monitor_data.data_id;

DROP TEMPORARY TABLE IF EXISTS tmp_hours;

-- -----------------------------------------------------------------------------
-- 3) 自检：应输出 4 个片区、近 7 天 1008 行、SIMULATED 与 REANALYSIS 并存
-- -----------------------------------------------------------------------------
SELECT r.region_id,
       r.region_name,
       COUNT(m.data_id)                                   AS recent_rows,
       COUNT(DISTINCT m.sensor_id)                        AS sensors,
       MIN(m.collect_at)                                  AS first_at,
       MAX(m.collect_at)                                  AS last_at
FROM core_region r
LEFT JOIN env_monitor_data m
       ON m.region_id = r.region_id
      AND m.collect_at >= '2026-11-25 00:00:00'
      AND m.collect_at <  '2026-12-02 00:00:00'
GROUP BY r.region_id, r.region_name
ORDER BY r.region_id;

SELECT source_type, COUNT(*) AS rows_cnt FROM env_monitor_data GROUP BY source_type;
