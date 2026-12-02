-- =============================================================================
-- 02_res_dirty_cases.sql  资源域脏数据负例（全部应当被拒绝）
-- -----------------------------------------------------------------------------
-- 用法（故意让 mysql 不中断，观察每条的 ERROR）：
--   mysql --force -h127.0.0.1 -P3307 -uroot lincao < db/testdata/res/02_res_dirty_cases.sql
-- 期望：至少 3 条 ERROR；本文件实际包含 9 条台账/外键脏数据
--       + 5 条变动表 CHECK 脏数据 + 2 条 append-only 拦截，共 16 条。
-- 说明：若某条意外成功，会留下 9901+ 的测试行；正常情况下一行都进不去。
--       不要把本文件接入 CI 的“必须成功”步骤，应逐条断言“必须失败”。
-- =============================================================================

SET NAMES utf8mb4;

-- 1) TREE 同时填了数量与面积：应被 ck_res_unit_exclusive 拒绝
INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at)
VALUES
  (9901, 'RES-DIRTY-0001', 'TREE', 201, 2, '油松', 100, 1.00, 'GROWING', '2026-01-01');

-- 2) TREE 数量、面积都不填：应被 ck_res_unit_exclusive 拒绝
INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at)
VALUES
  (9902, 'RES-DIRTY-0002', 'TREE', 201, 2, '油松', NULL, NULL, 'GROWING', '2026-01-01');

-- 3) GRASS 把面积填进了数量列：应被 ck_res_unit_exclusive 拒绝
INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at)
VALUES
  (9903, 'RES-DIRTY-0003', 'GRASS', 202, 2, '羊草', 12.50, NULL, 'MATURE', '2026-01-01');

-- 4) 资源类型填 SHRUB：应被 ck_res_type 拒绝
INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at)
VALUES
  (9904, 'RES-DIRTY-0004', 'SHRUB', 201, 2, '灌木', 100, NULL, 'GROWING', '2026-01-01');

-- 5) 生长状态填 OLD：应被 ck_res_growth 拒绝
INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at)
VALUES
  (9905, 'RES-DIRTY-0005', 'TREE', 201, 2, '油松', 100, NULL, 'OLD', '2026-01-01');

-- 6) 草地面积为负：应被 ck_res_area 拒绝
INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at)
VALUES
  (9906, 'RES-DIRTY-0006', 'GRASS', 202, 2, '羊草', NULL, -1.00, 'MATURE', '2026-01-01');

-- 7) 资源编号重复：应被 uk_res_code 拒绝
INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at)
VALUES
  (9907, 'RES-20260101-00001', 'TREE', 201, 2, '油松', 100, NULL, 'GROWING', '2026-01-01');

-- 8) 区域不存在：应被 fk_res_region 拒绝
INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at)
VALUES
  (9908, 'RES-DIRTY-0008', 'TREE', 9999, 2, '油松', 100, NULL, 'GROWING', '2026-01-01');

-- 9) 组织不存在：应被 fk_res_org 拒绝
INSERT INTO res_resource
  (resource_id, resource_code, resource_type, region_id, org_id, species_name,
   quantity, area_ha, growth_status, planted_at)
VALUES
  (9909, 'RES-DIRTY-0009', 'TREE', 201, 9999, '油松', 100, NULL, 'GROWING', '2026-01-01');

-- 10) 变动类型填 CREATE：应被 ck_rc_change_type 拒绝
INSERT INTO res_resource_change
  (change_id, resource_id, org_id, resource_type, change_type, change_reason,
   quantity_before, quantity_after, area_before_ha, area_after_ha,
   growth_before, growth_after, region_before, region_after,
   changed_at, operator_id, batch_id)
VALUES
  (9901, 1001, 2, 'TREE', 'CREATE', '非法类型', 1150, 1150, NULL, NULL,
   'GROWING', 'GROWING', 201, 201, '2026-12-02 08:00:00', 106, NULL);

-- 11) INCREASE 但数量反而减少：应被 ck_rc_inc 拒绝
INSERT INTO res_resource_change
  (change_id, resource_id, org_id, resource_type, change_type, change_reason,
   quantity_before, quantity_after, area_before_ha, area_after_ha,
   growth_before, growth_after, region_before, region_after,
   changed_at, operator_id, batch_id)
VALUES
  (9902, 1001, 2, 'TREE', 'INCREASE', '方向错误', 1150, 1100, NULL, NULL,
   'GROWING', 'GROWING', 201, 201, '2026-12-02 08:01:00', 106, NULL);

-- 12) UPDATE 却改了数量：应被 ck_rc_stock_flat（及 ck_rc_update_one_dim）拒绝
INSERT INTO res_resource_change
  (change_id, resource_id, org_id, resource_type, change_type, change_reason,
   quantity_before, quantity_after, area_before_ha, area_after_ha,
   growth_before, growth_after, region_before, region_after,
   changed_at, operator_id, batch_id)
VALUES
  (9903, 1001, 2, 'TREE', 'UPDATE', '状态更新不应改数量', 1150, 1151, NULL, NULL,
   'GROWING', 'GROWING', 201, 201, '2026-12-02 08:02:00', 106, NULL);

-- 13) TREE 变动把面积列填上：应被 ck_rc_unit_exclusive 拒绝
INSERT INTO res_resource_change
  (change_id, resource_id, org_id, resource_type, change_type, change_reason,
   quantity_before, quantity_after, area_before_ha, area_after_ha,
   growth_before, growth_after, region_before, region_after,
   changed_at, operator_id, batch_id)
VALUES
  (9904, 1001, 2, 'TREE', 'INCREASE', '单位混填', 0, 10, 0.00, 1.00,
   NULL, 'GROWING', 201, 201, '2026-12-02 08:03:00', 106, NULL);

-- 14) 变动原因为空：应被 ck_rc_reason 拒绝
INSERT INTO res_resource_change
  (change_id, resource_id, org_id, resource_type, change_type, change_reason,
   quantity_before, quantity_after, area_before_ha, area_after_ha,
   growth_before, growth_after, region_before, region_after,
   changed_at, operator_id, batch_id)
VALUES
  (9905, 1001, 2, 'TREE', 'INCREASE', '   ', 0, 10, NULL, NULL,
   NULL, 'GROWING', 201, 201, '2026-12-02 08:04:00', 106, NULL);

-- 15) 直接 UPDATE 已提交的变动记录：应被 trg_res_change_no_update 拒绝（1644）
UPDATE res_resource_change SET change_reason = '篡改原因' WHERE change_id = 2001;

-- 16) 直接 DELETE 已提交的变动记录：应被 trg_res_change_no_delete 拒绝（1644）
DELETE FROM res_resource_change WHERE change_id = 2001;

-- =============================================================================
-- 期望结果：以上 16 条全部报错；最后两条的消息为“资源变动记录只增不删，禁止 UPDATE/DELETE”。
-- =============================================================================
