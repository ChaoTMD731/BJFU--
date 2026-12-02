-- 统计分析域测试数据（V050）
-- 仅用于本地/隔离测试库；重复执行前先清空本域三表（子表优先）。
-- 依赖：V001 种子（org 1–4、person 101–106、region 201–204）
--
-- 覆盖：
--   rpt_report_template  5 条（4 种 stat_metric 各 1 条 + 1 条停用）
--   rpt_template_grant   7 条（覆盖 SYS_ADMIN/DATA_ADMIN/RANGER/SUPERVISOR/PUBLIC 五种角色）
--   rpt_report           4 条（2 条 AUTO、2 条 MANUAL；含 1 条 EXPIRED）

DELETE FROM rpt_template_grant;
DELETE FROM rpt_report;
DELETE FROM rpt_report_template;

-- 1) 模板：4 种指标各一 + 1 条停用
INSERT INTO rpt_report_template
  (template_id, template_code, template_name, org_id, stat_dimension, stat_metric, period_type,
   file_name_pattern, is_active, created_by)
VALUES
  (9101, 'RPT-20261202-00001', '松山监测日均日报', 1, 'TIME',   'ENV_DAILY',     'DAILY',   'rpt_env_{region}_{period}.csv', 1, 101),
  (9102, 'RPT-20261202-00002', '资源存量月报',     1, 'REGION', 'RES_STOCK',     'MONTHLY', 'rpt_res_{region}_{period}.csv', 1, 101),
  (9103, 'RPT-20261202-00003', '预警次数周报',     2, 'REGION', 'WARN_COUNT',    'WEEKLY',  'rpt_warn_{period}.csv',         1, 102),
  (9104, 'RPT-20261202-00004', '设备在线率日报',   1, 'DEVICE', 'DEVICE_ONLINE', 'DAILY',   'rpt_dev_{period}.csv',          1, 101),
  (9105, 'RPT-20261202-00005', '停用模板（不生成）',1, 'TIME',   'ENV_DAILY',     'WEEKLY',  NULL,                            0, 101);

-- 2) 授权：五种角色各覆盖
INSERT INTO rpt_template_grant (template_id, role_code, can_download, granted_by) VALUES
  (9101, 'DATA_ADMIN', 1, 101),
  (9101, 'RANGER',     0, 101),
  (9101, 'PUBLIC',     0, 101),
  (9102, 'DATA_ADMIN', 1, 101),
  (9102, 'SUPERVISOR', 1, 101),
  (9103, 'SUPERVISOR', 1, 102),
  (9104, 'SYS_ADMIN',  0, 101);

-- 3) 生成记录：2 AUTO + 2 MANUAL（含 1 条 EXPIRED）
INSERT INTO rpt_report
  (report_id, template_id, org_id, period_start, period_end, trigger_mode, file_path,
   row_count, report_status, generated_by, generated_at)
VALUES
  (9201, 9101, 1, '2024-01-01 00:00:00', '2024-02-01 00:00:00', 'AUTO',
   'data/reports/9101_20240101_20240201.csv',   62, 'GENERATED', NULL, '2024-02-01 00:10:00'),
  (9202, 9102, 1, '2024-01-01 00:00:00', '2024-02-01 00:00:00', 'AUTO',
   'data/reports/9102_20240101_20240201.csv',    8, 'GENERATED', NULL, '2024-02-01 00:11:00'),
  (9203, 9103, 2, '2024-02-01 00:00:00', '2024-03-01 00:00:00', 'MANUAL',
   'data/reports/9103_20240201_20240301.csv',    5, 'GENERATED', 102, '2024-03-01 09:30:00'),
  (9204, 9104, 1, '2024-03-01 00:00:00', '2024-04-01 00:00:00', 'MANUAL',
   'data/reports/9104_20240301_20240401.csv',    2, 'EXPIRED',   101, '2024-04-01 08:00:00');

-- 4) 覆盖度自检（应输出 5 / 7 / 4）
SELECT 'rpt_report_template' AS object_name, COUNT(*) AS cnt FROM rpt_report_template
UNION ALL SELECT 'rpt_template_grant', COUNT(*) FROM rpt_template_grant
UNION ALL SELECT 'rpt_report',         COUNT(*) FROM rpt_report;
