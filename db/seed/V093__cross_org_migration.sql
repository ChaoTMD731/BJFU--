-- =============================================================================
-- V093 跨组织迁移演示数据（302：东沟 → 北岭）
-- -----------------------------------------------------------------------------
-- 用途：验证"设备归属组织与部署片区组织分离"时的可见性规则：
--   * 设备归属 = core_device.org_id（不随部署变化）；
--   * 可见性按归属组织判定：org2 的账号可见 302，即便它此刻部署在 org3 的 203；
--   * org3 的账号看不到 302（不是它的资产），但能在 203 的片区统计/地图上看到该片区本身。
-- 幂等：先关旧部署（若未关），再插入新部署（ON DUPLICATE KEY）。
-- =============================================================================

SET NAMES utf8mb4;

-- 1) 关闭 302 的旧部署（2026-07-01 迁出）
UPDATE core_device_deployment
   SET end_at = '2026-07-01 00:00:00'
 WHERE deploy_id = 503 AND (end_at IS NULL OR end_at > '2026-07-01 00:00:00');

-- 2) 新部署：302 → 203 北岭片区（org3），当前有效
INSERT INTO core_device_deployment (deploy_id, device_id, region_id, start_at, end_at, changed_by, remark)
VALUES (514, 302, 203, '2026-07-01 00:00:00', NULL, 103, '跨组织迁移演示：东沟摄像头调拨至北岭')
ON DUPLICATE KEY UPDATE deploy_id = deploy_id;

-- 3) 自检
SELECT d.device_id, d.device_name, d.org_id AS owner_org,
       dep.region_id AS deployed_region, g.org_id AS deployed_org
  FROM core_device d
  JOIN core_device_deployment dep
    ON dep.device_id = d.device_id
   AND dep.start_at <= UTC_TIMESTAMP()
   AND (dep.end_at IS NULL OR dep.end_at > UTC_TIMESTAMP())
  JOIN core_region g ON g.region_id = dep.region_id
 WHERE d.device_id = 302;
