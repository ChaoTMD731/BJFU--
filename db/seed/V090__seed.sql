-- =============================================================================
-- V090__seed.sql  初始化种子数据（演示与联调基线）
-- -----------------------------------------------------------------------------
-- 归属：组长（仅组长可改）
-- 幂等：全部使用 INSERT ... ON DUPLICATE KEY UPDATE <pk>=<pk>（重复执行不报错、不产生脏数据）
-- 口令：所有账号统一为 Passw0rd!（仅演示用），哈希格式 sha256$<salt>$<hex>
--
-- 真实锚点（v1.1，2026-11-30 定）：
--   组织：北京松山国家级自然保护区管理处（FARM，org_id=1）
--         下设东沟、西坡两个管护站，东沟下挂一号护林点
--   区域：松山保护区四个片区（2 森林 + 2 草地），挂在对应管护站
--   气象：两名虚拟测点（305 温度 / 306 湿度）部署在 201 东沟片区，
--         数据来自 ERA5-Land，回填窗口 2022-01-01 起
--   ⚠ 待核实：各片区中心经纬度与面积（TODO 见 docs/db/数据来源说明.md 的待确认清单）
-- =============================================================================

SET NAMES utf8mb4;

-- 1) 组织树（松山管理处 → 两个管护站 → 一个护林点）
INSERT INTO core_org (org_id, parent_id, org_path, org_level, org_type, org_name, org_code) VALUES
  (1, NULL, '/1/',     0, 'FARM',    '北京松山国家级自然保护区管理处', 'ORG-FARM-0001'),
  (2, 1,    '/1/2/',   1, 'STATION', '松山管理处·东沟管护站',          'ORG-STA-0001'),
  (3, 1,    '/1/3/',   1, 'STATION', '松山管理处·西坡管护站',          'ORG-STA-0002'),
  (4, 2,    '/1/2/4/', 2, 'POST',    '东沟一号护林点',                'ORG-POST-0001')
ON DUPLICATE KEY UPDATE
  org_name = VALUES(org_name),  org_code = VALUES(org_code),
  parent_id = VALUES(parent_id), org_path = VALUES(org_path), org_level = VALUES(org_level);

-- 2) 人员（职务与姓名均为演示用，不代表真实人员）
INSERT INTO core_person (person_id, person_code, person_name, phone, org_id, employ_status) VALUES
  (101, 'P-0001', '张林场', '13800000001', 1, 'ACTIVE'),
  (102, 'P-0002', '李站长', '13800000002', 2, 'ACTIVE'),
  (103, 'P-0003', '王护林', '13800000003', 2, 'ACTIVE'),
  (104, 'P-0004', '赵护林', '13800000004', 3, 'ACTIVE'),
  (105, 'P-0005', '陈监管', '13800000005', 1, 'ACTIVE'),
  (106, 'P-0006', '周数据', '13800000006', 1, 'ACTIVE')
ON DUPLICATE KEY UPDATE person_id = person_id;

-- 3) 区域：松山保护区的四个**管理片区**（2 森林 + 2 草地）
--    ⚠ 片区名称/边界是管理示意划分，官方无对应的"片区"面积，故 area_ha 置 NULL（契约允许）
--    真实官方数据：总面积 6,212.96 ha；核心区 2,603.48 / 缓冲区 1,528.50 / 实验区 2,080.98 ha
--    保护区边界（官方换算）：115.7289–115.8772E，40.4847–40.5944N
--    201 的坐标与 ERA5-Land 取样格点（115.8E / 40.5N）一致，便于说明"数据代表该片区"
INSERT INTO core_region (region_id, region_code, region_name, region_type, org_id, longitude, latitude, area_ha) VALUES
  (201, 'REG-20260101-00001', '松山保护区·东沟片区', 'FOREST', 2, 115.8000000, 40.5000000, NULL),
  (202, 'REG-20260101-00002', '松山保护区·西坡草甸', 'GRASS',  2, 115.8500000, 40.5400000, NULL),
  (203, 'REG-20260101-00003', '松山保护区·北岭片区', 'FOREST', 3, 115.7400000, 40.5700000, NULL),
  (204, 'REG-20260101-00004', '松山保护区·南滩草甸', 'GRASS',  3, 115.8300000, 40.4900000, NULL)
ON DUPLICATE KEY UPDATE
  region_name = VALUES(region_name), region_type = VALUES(region_type),
  org_id = VALUES(org_id), longitude = VALUES(longitude), latitude = VALUES(latitude),
  area_ha = VALUES(area_ha);

-- 4) 设备档案（2 台实体传感器 + 1 摄像头 + 1 预警器 + 2 台 ERA5 虚拟测点）
INSERT INTO core_device (device_id, device_code, device_name, device_type, model, purchased_at, warranty_until,
                         install_region_id, install_person_id, install_at, org_id) VALUES
  (301, 'DEV-20260101-00001', '东沟温湿度传感器', 'SENSOR', 'TH-2000', '2026-01-05', '2029-01-04', 201, 102, '2026-01-10 02:00:00', 2),
  (302, 'DEV-20260101-00002', '东沟防火摄像头',   'CAMERA', 'CAM-4K',  '2026-01-05', '2029-01-04', 201, 102, '2026-01-10 02:30:00', 2),
  (303, 'DEV-20260101-00003', '北岭火险预警器',   'ALARM',  'AL-100',  '2026-01-06', '2028-01-05', 203, 104, '2026-01-11 03:00:00', 3),
  (304, 'DEV-20260101-00004', '北岭土壤传感器',   'SENSOR', 'SM-300',  '2026-01-06', '2029-01-05', 203, 104, '2026-01-11 03:20:00', 3),
  -- ERA5-Land 回填专用：虚拟测点不是真实硬件，型号记为数据源，便于追溯
  (305, 'DEV-20260101-00005', '松山气象测点·温度（虚拟）', 'SENSOR', 'ERA5-Land', NULL, NULL, 201, 102, '2022-01-01 00:00:00', 2),
  (306, 'DEV-20260101-00006', '松山气象测点·湿度（虚拟）', 'SENSOR', 'ERA5-Land', NULL, NULL, 201, 102, '2022-01-01 00:00:00', 2)
ON DUPLICATE KEY UPDATE
  device_name = VALUES(device_name), install_region_id = VALUES(install_region_id),
  install_at = VALUES(install_at), org_id = VALUES(org_id);

-- 5) 传感器（与设备 1:0..1；device_type 与所挂设备一致，由复合外键保证）
--    虚拟测点的 protocol 为 NULL（无硬件通道），量程按数据实际范围反推
INSERT INTO core_sensor (sensor_id, sensor_code, device_id, device_type, metric_type, protocol, range_min, range_max) VALUES
  (401, 'SEN-20260101-00001', 301, 'SENSOR', 'TEMP',     'MQTT', -40.00, 80.00),
  (402, 'SEN-20260101-00002', 304, 'SENSOR', 'SOIL',     'MQTT',   0.00, 100.00),
  (403, 'SEN-20260101-00003', 302, 'CAMERA', 'IMAGE',    'HTTP',  NULL,  NULL),
  (404, 'SEN-20260101-00004', 305, 'SENSOR', 'TEMP',     NULL,   -40.00, 50.00),
  (405, 'SEN-20260101-00005', 306, 'SENSOR', 'HUMIDITY', NULL,     0.00, 100.00)
ON DUPLICATE KEY UPDATE
  metric_type = VALUES(metric_type), range_min = VALUES(range_min), range_max = VALUES(range_max);

-- 6) 设备部署历史
--    设备 301：先在 202 草甸，2026-06-01 迁到 201 片区（换区轨迹示例）
--    虚拟测点 305/306：自 2022-01-01 起持续在位，end_at 留 NULL（数据窗口由导入脚本控制）
INSERT INTO core_device_deployment (deploy_id, device_id, region_id, start_at, end_at, changed_by, remark) VALUES
  (501, 301, 202, '2026-01-10 02:00:00', '2026-06-01 00:00:00', 102, '初始部署在草甸'),
  (502, 301, 201, '2026-06-01 00:00:00', NULL,                  102, '按防火需要迁至林区'),
  (503, 302, 201, '2026-01-10 02:30:00', NULL,                  102, '初始部署'),
  (504, 303, 203, '2026-01-11 03:00:00', NULL,                  104, '初始部署'),
  (505, 304, 203, '2026-01-11 03:20:00', NULL,                  104, '初始部署'),
  (506, 305, 201, '2022-01-01 00:00:00', NULL,                  102, 'ERA5-Land 回填用虚拟部署'),
  (507, 306, 201, '2022-01-01 00:00:00', NULL,                  102, 'ERA5-Land 回填用虚拟部署')
ON DUPLICATE KEY UPDATE
  region_id = VALUES(region_id), start_at = VALUES(start_at), end_at = VALUES(end_at);

-- 7) 区域负责人任期：区域 201 一主责 + 一协管；人员 104 同时负责 203 与 204（一人多地）
INSERT INTO core_region_owner (assign_id, region_id, person_id, duty_type, start_at, end_at, assigned_by, remark) VALUES
  (601, 201, 102, 'PRIMARY', '2026-01-01 00:00:00', NULL, 101, '东沟片区主责'),
  (602, 201, 103, 'DEPUTY',  '2026-01-01 00:00:00', NULL, 101, '协管'),
  (603, 202, 103, 'RANGER',  '2026-01-01 00:00:00', NULL, 101, '西坡草甸护林员'),
  (604, 203, 104, 'PRIMARY', '2026-01-01 00:00:00', NULL, 101, '北岭片区主责'),
  (605, 204, 104, 'RANGER',  '2026-01-01 00:00:00', NULL, 101, '南滩草甸护林员'),
  -- 历史任期：2025 年 201 的负责人是 104，2026 年起换为 102（可追溯示例）
  (606, 201, 104, 'PRIMARY', '2025-01-01 00:00:00', '2026-01-01 00:00:00', 101, '上一年度负责人')
ON DUPLICATE KEY UPDATE assign_id = assign_id;

-- 8) 角色（对应任务书五类角色）
INSERT INTO platform_role (role_id, role_code, role_name, description) VALUES
  (1, 'SYS_ADMIN',  '系统管理员', '账号与权限、设备档案、预警规则、报表模板审核'),
  (2, 'DATA_ADMIN', '数据管理员', '录入校验资源、处理监测异常、生成报表'),
  (3, 'RANGER',     '区域护林员', '查看辖区数据、处理预警、巡检维护、更新资源变动'),
  (4, 'PUBLIC',     '公众用户',   '查看公开统计与监测信息、上报异常'),
  (5, 'SUPERVISOR', '监管人员',   '查看全量数据与操作记录、监督预警处理时效')
ON DUPLICATE KEY UPDATE role_id = role_id;

-- 9) 账号（口令统一 Passw0rd!）；702 演示「一个账号多角色」
INSERT INTO platform_account (account_id, account_name, password_hash, person_id, org_id) VALUES
  (701, 'admin',      'sha256$07cc5e9fa9f5cbb6861b0e247b123683$c41c1b6425178c0efd6bb62bf820895853988217d2fcd124824fb2791b64922e', 101, 1),
  (702, 'liStation',  'sha256$07cc5e9fa9f5cbb6861b0e247b123683$c41c1b6425178c0efd6bb62bf820895853988217d2fcd124824fb2791b64922e', 102, 2),
  (703, 'wangRanger', 'sha256$07cc5e9fa9f5cbb6861b0e247b123683$c41c1b6425178c0efd6bb62bf820895853988217d2fcd124824fb2791b64922e', 103, 2),
  (704, 'dataAdmin',  'sha256$07cc5e9fa9f5cbb6861b0e247b123683$c41c1b6425178c0efd6bb62bf820895853988217d2fcd124824fb2791b64922e', 106, 1),
  (705, 'publicUser', 'sha256$07cc5e9fa9f5cbb6861b0e247b123683$c41c1b6425178c0efd6bb62bf820895853988217d2fcd124824fb2791b64922e', NULL, 1),
  (706, 'supervisor', 'sha256$07cc5e9fa9f5cbb6861b0e247b123683$c41c1b6425178c0efd6bb62bf820895853988217d2fcd124824fb2791b64922e', 105, 1)
ON DUPLICATE KEY UPDATE account_id = account_id;

-- 10) 账号-角色（702 拥有 RANGER + DATA_ADMIN 两个角色）
INSERT INTO platform_account_role (account_id, role_id, granted_by) VALUES
  (701, 1, 701),
  (702, 3, 701),
  (702, 2, 701),
  (703, 3, 701),
  (704, 2, 701),
  (705, 4, 701),
  (706, 5, 701)
ON DUPLICATE KEY UPDATE account_id = account_id;

-- 11) 业务编号序列
INSERT INTO sys_sequence (seq_name, next_val) VALUES
  ('REG', 5), ('DEV', 7), ('SEN', 6), ('WARN', 1), ('RPT', 1), ('RES', 1)
ON DUPLICATE KEY UPDATE next_val = GREATEST(sys_sequence.next_val, VALUES(next_val));

-- 12) 自检：打印基线数量（CI 日志里可见）
SELECT 'core_org' AS table_name, COUNT(*) AS rows_cnt FROM core_org
UNION ALL SELECT 'core_person',  COUNT(*) FROM core_person
UNION ALL SELECT 'core_region',  COUNT(*) FROM core_region
UNION ALL SELECT 'core_device',  COUNT(*) FROM core_device
UNION ALL SELECT 'core_sensor',  COUNT(*) FROM core_sensor
UNION ALL SELECT 'core_device_deployment', COUNT(*) FROM core_device_deployment
UNION ALL SELECT 'core_region_owner',      COUNT(*) FROM core_region_owner
UNION ALL SELECT 'platform_account',       COUNT(*) FROM platform_account
UNION ALL SELECT 'platform_account_role',  COUNT(*) FROM platform_account_role;
