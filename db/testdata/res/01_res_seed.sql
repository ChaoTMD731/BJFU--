-- =============================================================================
-- 01_res_seed.sql  资源管理域测试数据（V030）
-- -----------------------------------------------------------------------------
-- 用法：在 V001 + V010 + V090 + V030 之后执行
--   mysql -h127.0.0.1 -P3307 -uroot lincao < db/testdata/res/01_res_seed.sql
-- 幂等：先灌入临时表，再 INSERT ... SELECT ... WHERE NOT EXISTS（按主键去重）；
--       重复执行不重复、不触发 append-only 触发器，也不依赖 INSERT IGNORE。
-- 规模：res_resource 12 条（6 树木 + 6 草地）；res_resource_change 16 条。
-- 口径：树木只填 quantity（棵），草地只填 area_ha（公顷），绝不混填。
-- 历史：每行资源都有初始 INCREASE；另含 2 条减少、1 条状态更新、1 条迁区。
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 1) 资源台账
-- -----------------------------------------------------------------------------
CREATE TEMPORARY TABLE tmp_res_seed LIKE res_resource;

INSERT INTO tmp_res_seed
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at, created_at, updated_at)
VALUES
  (1001, 'RES-20260101-00001', 'TREE',  201, 2, '油松',       1150, NULL,  'GROWING', '2018-04-12', '2026-11-20 08:00:00', '2026-12-01 09:30:00'),
  (1002, 'RES-20260101-00002', 'TREE',  201, 2, '华北落叶松',  800, NULL,  'MATURE',  '2015-05-20', '2026-11-20 08:05:00', '2026-11-20 08:05:00'),
  (1003, 'RES-20260101-00003', 'TREE',  201, 2, '蒙古栎',      650, NULL,  'GROWING', '2019-06-15', '2026-11-20 08:10:00', '2026-11-20 08:10:00'),
  (1004, 'RES-20260101-00004', 'GRASS', 202, 2, '羊草',       NULL, 11.00, 'MATURE',  '2017-08-01', '2026-11-20 08:15:00', '2026-12-01 10:00:00'),
  (1005, 'RES-20260101-00005', 'GRASS', 202, 2, '披碱草',     NULL,  8.75, 'GROWING', '2020-05-10', '2026-11-20 08:20:00', '2026-11-20 08:20:00'),
  (1006, 'RES-20260101-00006', 'GRASS', 202, 2, '苔草',       NULL, 20.00, 'MATURE',  '2016-09-01', '2026-11-20 08:25:00', '2026-11-20 08:25:00'),
  (1007, 'RES-20260101-00007', 'GRASS', 201, 2, '羊草',       NULL,  3.20, 'MATURE',  '2018-08-01', '2026-11-20 08:30:00', '2026-12-01 11:00:00'),
  (1008, 'RES-20260101-00008', 'TREE',  203, 3, '油松',       950, NULL,  'MATURE',  '2014-07-01', '2026-11-20 08:35:00', '2026-11-20 08:35:00'),
  (1009, 'RES-20260101-00009', 'TREE',  203, 3, '蒙古栎',      300, NULL,  'GROWING', '2025-04-20', '2026-11-20 08:40:00', '2026-11-30 15:00:00'),
  (1010, 'RES-20260101-00010', 'GRASS', 204, 3, '披碱草',     NULL, 15.30, 'MATURE',  '2017-06-01', '2026-11-20 08:45:00', '2026-11-20 08:45:00'),
  (1011, 'RES-20260101-00011', 'GRASS', 204, 3, '苔草',       NULL,  9.80, 'GROWING', '2021-05-15', '2026-11-20 08:50:00', '2026-11-20 08:50:00'),
  (1012, 'RES-20260101-00012', 'TREE',  203, 3, '山杨',        420, NULL,  'SEEDLING','2024-04-10', '2026-11-20 08:55:00', '2026-11-20 08:55:00');

INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at, created_at, updated_at)
SELECT
  s.resource_id, s.resource_code, s.resource_type, s.region_id, s.org_id, s.species_name,
  s.quantity, s.area_ha, s.growth_status, s.planted_at, s.created_at, s.updated_at
FROM tmp_res_seed s
WHERE NOT EXISTS (SELECT 1 FROM res_resource r WHERE r.resource_id = s.resource_id);

DROP TEMPORARY TABLE tmp_res_seed;

-- -----------------------------------------------------------------------------
-- 2) 变动记录
--    首次 INCREASE 的 before 为 0（数量）或 0.00（面积），growth_before 为 NULL；
--    迁区是一条 UPDATE：region_before=202、region_after=201，数量/面积/状态不变。
-- -----------------------------------------------------------------------------
CREATE TEMPORARY TABLE tmp_res_change_seed LIKE res_resource_change;

INSERT INTO tmp_res_change_seed
  (change_id, resource_id, org_id, resource_type, change_type, change_reason,
   quantity_before, quantity_after, area_before_ha, area_after_ha,
   growth_before, growth_after, region_before, region_after,
   changed_at, operator_id, batch_id, created_at)
VALUES
  (2001, 1001, 2, 'TREE',  'INCREASE', '初始建档：2018年东沟油松造林',            0, 1200, NULL, NULL, NULL, 'GROWING', 201, 201, '2026-11-20 08:00:00', 106, NULL, '2026-11-20 08:00:00'),
  (2002, 1002, 2, 'TREE',  'INCREASE', '初始建档：华北落叶松',                   0,  800, NULL, NULL, NULL, 'MATURE',  201, 201, '2026-11-20 08:05:00', 106, NULL, '2026-11-20 08:05:00'),
  (2003, 1003, 2, 'TREE',  'INCREASE', '初始建档：蒙古栎',                       0,  650, NULL, NULL, NULL, 'GROWING', 201, 201, '2026-11-20 08:10:00', 106, NULL, '2026-11-20 08:10:00'),
  (2004, 1004, 2, 'GRASS', 'INCREASE', '初始建档：东沟草甸羊草',              NULL, NULL,  0.00, 12.50, NULL, 'MATURE',  202, 202, '2026-11-20 08:15:00', 106, NULL, '2026-11-20 08:15:00'),
  (2005, 1005, 2, 'GRASS', 'INCREASE', '初始建档：东沟草甸披碱草',            NULL, NULL,  0.00,  8.75, NULL, 'GROWING', 202, 202, '2026-11-20 08:20:00', 106, NULL, '2026-11-20 08:20:00'),
  (2006, 1006, 2, 'GRASS', 'INCREASE', '初始建档：东沟草甸苔草',              NULL, NULL,  0.00, 20.00, NULL, 'MATURE',  202, 202, '2026-11-20 08:25:00', 106, NULL, '2026-11-20 08:25:00'),
  (2007, 1007, 2, 'GRASS', 'INCREASE', '初始建档：西坡草甸羊草',              NULL, NULL,  0.00,  3.20, NULL, 'MATURE',  202, 202, '2026-11-20 08:30:00', 106, NULL, '2026-11-20 08:30:00'),
  (2008, 1007, 2, 'GRASS', 'UPDATE',   '资源迁区：202西坡草甸→201东沟片区（管护调整）', NULL, NULL, 3.20, 3.20, 'MATURE', 'MATURE', 202, 201, '2026-12-01 11:00:00', 106, 'BATCH-20261201-03', '2026-12-01 11:00:00'),
  (2009, 1008, 3, 'TREE',  'INCREASE', '初始建档：北岭油松',                     0,  950, NULL, NULL, NULL, 'MATURE',  203, 203, '2026-11-20 08:35:00', 106, NULL, '2026-11-20 08:35:00'),
  (2010, 1009, 3, 'TREE',  'INCREASE', '初始建档：北岭蒙古栎',                   0,  300, NULL, NULL, NULL, 'SEEDLING', 203, 203, '2026-11-20 08:40:00', 106, NULL, '2026-11-20 08:40:00'),
  (2011, 1009, 3, 'TREE',  'UPDATE',   '生长状态更新：幼苗→成长期',          300,  300, NULL, NULL, 'SEEDLING', 'GROWING', 203, 203, '2026-11-30 15:00:00', 106, 'BATCH-20261130-01', '2026-11-30 15:00:00'),
  (2012, 1010, 3, 'GRASS', 'INCREASE', '初始建档：南滩草甸披碱草',            NULL, NULL,  0.00, 15.30, NULL, 'MATURE',  204, 204, '2026-11-20 08:45:00', 106, NULL, '2026-11-20 08:45:00'),
  (2013, 1011, 3, 'GRASS', 'INCREASE', '初始建档：南滩草甸苔草',              NULL, NULL,  0.00,  9.80, NULL, 'GROWING', 204, 204, '2026-11-20 08:50:00', 106, NULL, '2026-11-20 08:50:00'),
  (2014, 1012, 3, 'TREE',  'INCREASE', '初始建档：北岭山杨',                     0,  420, NULL, NULL, NULL, 'SEEDLING', 203, 203, '2026-11-20 08:55:00', 106, NULL, '2026-11-20 08:55:00'),
  (2015, 1001, 2, 'TREE',  'DECREASE', '抚育间伐：采伐50株',                  1200, 1150, NULL, NULL, 'GROWING', 'GROWING', 201, 201, '2026-12-01 09:30:00', 106, 'BATCH-20261201-01', '2026-12-01 09:30:00'),
  (2016, 1004, 2, 'GRASS', 'DECREASE', '割草利用：减少1.50公顷',              NULL, NULL, 12.50, 11.00, 'MATURE', 'MATURE', 202, 202, '2026-12-01 10:00:00', 106, 'BATCH-20261201-02', '2026-12-01 10:00:00');

INSERT INTO res_resource_change
  (change_id, resource_id, org_id, resource_type, change_type, change_reason,
   quantity_before, quantity_after, area_before_ha, area_after_ha,
   growth_before, growth_after, region_before, region_after,
   changed_at, operator_id, batch_id, created_at)
SELECT
  s.change_id, s.resource_id, s.org_id, s.resource_type, s.change_type, s.change_reason,
  s.quantity_before, s.quantity_after, s.area_before_ha, s.area_after_ha,
  s.growth_before, s.growth_after, s.region_before, s.region_after,
  s.changed_at, s.operator_id, s.batch_id, s.created_at
FROM tmp_res_change_seed s
WHERE NOT EXISTS (SELECT 1 FROM res_resource_change c WHERE c.change_id = s.change_id);

DROP TEMPORARY TABLE tmp_res_change_seed;

-- -----------------------------------------------------------------------------
-- 3) 自检（CI 与证据截图直接看这些结果）
-- -----------------------------------------------------------------------------
SELECT 'res_resource' AS object_name, COUNT(*) AS rows_cnt, 12 AS expected_cnt
FROM res_resource WHERE resource_id BETWEEN 1001 AND 1012
UNION ALL
SELECT 'res_resource_change', COUNT(*), 16
FROM res_resource_change WHERE change_id BETWEEN 2001 AND 2016;

SELECT region_id, region_name, tree_quantity, grass_area_ha, resource_count
FROM v_res_region_stock
ORDER BY region_id;

SELECT org_id, resource_type, growth_status, resource_count, total_quantity, total_area_ha
FROM v_res_type_summary
ORDER BY org_id, resource_type, growth_status;

SELECT change_kind, COUNT(*) AS cnt
FROM v_res_change_detail
GROUP BY change_kind
ORDER BY change_kind;
