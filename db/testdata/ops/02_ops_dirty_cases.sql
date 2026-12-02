-- 设备运维域脏数据用例（预期全部被拒绝）
-- 用法：mysql --force ... < 02_ops_dirty_cases.sql
-- 期望：9 条语句全部报错，ops_device_status / ops_maintenance 行数不变。
-- 每条用例上的注释写明"应由哪个约束拒绝"，便于答辩时逐条演示。

-- 用例 1：电量 150%（CHECK ck_sts_battery）
INSERT INTO ops_device_status (status_id, device_id, region_id, collect_at, run_status, battery_pct)
VALUES (920001, 303, NULL, '2026-12-02 07:00:00', 'NORMAL', 150);

-- 用例 2：非便携设备（301 是 SENSOR）上报电量（触发器 trg_ops_status_bi）
INSERT INTO ops_device_status (status_id, device_id, region_id, collect_at, run_status, battery_pct)
VALUES (920002, 301, NULL, '2026-12-02 07:00:00', 'NORMAL', 88);

-- 用例 3：同一设备同一小时重复入库（UNIQUE uk_sts_device_time）
INSERT INTO ops_device_status (status_id, device_id, region_id, collect_at, run_status)
VALUES (920003, 301, NULL, '2026-12-01 07:00:00', 'NORMAL');

-- 用例 4：非法运行状态 BROKEN（CHECK ck_sts_run）
INSERT INTO ops_device_status (status_id, device_id, region_id, collect_at, run_status)
VALUES (920004, 302, NULL, '2026-12-02 07:00:00', 'BROKEN');

-- 用例 5：维护完成时间早于开始时间（CHECK ck_mnt_time）
INSERT INTO ops_maintenance
  (maintenance_id, maintenance_code, device_id, maintenance_type, started_at, finished_at,
   maintainer_id, content, result)
VALUES (920101, 'MNT-20261202-90001', 301, 'INSPECT', '2026-12-02 08:00:00', '2026-12-02 07:00:00',
        101, '时间倒挂用例', 'DONE');

-- 用例 6：维护开始时间早于派单时间（CHECK ck_mnt_plan）
INSERT INTO ops_maintenance
  (maintenance_id, maintenance_code, device_id, maintenance_type, planned_at, started_at,
   maintainer_id, content, result)
VALUES (920102, 'MNT-20261202-90002', 301, 'INSPECT', '2026-12-02 09:00:00', '2026-12-02 08:00:00',
        101, '先干后派单用例', 'DONE');

-- 用例 7：维护前状态与最近状态不一致（触发器 trg_ops_mnt_bi）
--         301 在 2026-12-02 06:00 的状态为 NORMAL，这里故意写成 OFFLINE
INSERT INTO ops_maintenance
  (maintenance_id, maintenance_code, device_id, maintenance_type, started_at, finished_at,
   maintainer_id, before_status, after_status, content, result)
VALUES (920103, 'MNT-20261202-90003', 301, 'REPAIR', '2026-12-02 06:30:00', '2026-12-02 07:00:00',
        101, 'OFFLINE', 'NORMAL', '前后状态不自洽用例', 'DONE');

-- 用例 8：更换类型未记录更换后状态（CHECK ck_mnt_replace）
INSERT INTO ops_maintenance
  (maintenance_id, maintenance_code, device_id, maintenance_type, started_at,
   maintainer_id, before_status, after_status, content, result)
VALUES (920104, 'MNT-20261202-90004', 304, 'REPLACE', '2026-12-02 07:10:00',
        104, NULL, NULL, '更换未写结果状态用例', 'DONE');

-- 用例 9：维护编号重复（UNIQUE uk_mnt_code）
INSERT INTO ops_maintenance
  (maintenance_id, maintenance_code, device_id, maintenance_type, started_at,
   maintainer_id, after_status, content, result)
VALUES (920105, 'MNT-20261202-00001', 304, 'INSPECT', '2026-12-02 07:20:00',
        104, 'NORMAL', '编号撞车用例', 'DONE');
