-- =============================================================================
-- db/dev/reset.sql  开发期重置脚本（仅本地/演示环境使用，禁止在生产执行）
-- 用法：mysql -h127.0.0.1 -P3307 -uroot -p lincao < db/dev/reset.sql
-- 说明：这是唯一允许出现 DROP TABLE 的脚本（migration 里禁止 DROP）
-- =============================================================================

SET FOREIGN_KEY_CHECKS = 0;

DROP VIEW IF EXISTS v_res_change_detail;
DROP VIEW IF EXISTS v_res_type_summary;
DROP VIEW IF EXISTS v_res_region_stock;
DROP VIEW IF EXISTS v_sensor_region;
DROP VIEW IF EXISTS v_person_current_regions;
DROP VIEW IF EXISTS v_region_current_owner;
DROP VIEW IF EXISTS v_device_current_deploy;

DROP TABLE IF EXISTS res_resource_change;
DROP TABLE IF EXISTS res_resource;
DROP TABLE IF EXISTS platform_audit_log;
DROP TABLE IF EXISTS platform_account_role;
DROP TABLE IF EXISTS platform_account;
DROP TABLE IF EXISTS platform_role;
DROP TABLE IF EXISTS sys_sequence;
DROP TABLE IF EXISTS core_region_owner;
DROP TABLE IF EXISTS core_device_deployment;
DROP TABLE IF EXISTS core_sensor;
DROP TABLE IF EXISTS core_device;
DROP TABLE IF EXISTS core_region;
DROP TABLE IF EXISTS core_person;
DROP TABLE IF EXISTS core_org;

SET FOREIGN_KEY_CHECKS = 1;

SELECT '已重置：所有 core_*/platform_*/res_* 表与视图已删除' AS status;
