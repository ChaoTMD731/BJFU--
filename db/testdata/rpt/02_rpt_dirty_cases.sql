-- 统计分析域脏数据用例（预期全部被拒绝）
-- 用法：mysql --force ... < 02_rpt_dirty_cases.sql
-- 期望：10 条语句全部报错，三张表行数不变（5 / 7 / 4）。
--
-- 用例 1：统计维度非法 SETTLEMENT（CHECK ck_tpl_dim）
-- 用例 2：统计指标非法 SALARY（CHECK ck_tpl_metric）
-- 用例 3：生成周期非法 YEARLY（CHECK ck_tpl_period）
-- 用例 4：模板编号重复（UNIQUE uk_tpl_code）
-- 用例 5：周期终点早于起点（CHECK ck_rpt_period）
-- 用例 6：触发方式非法 CRON（CHECK ck_rpt_mode）
-- 用例 7：MANUAL 未记录操作人（CHECK ck_rpt_manual）
-- 用例 8：引用不存在的模板（外键 fk_rpt_tpl）
-- 用例 9：同模板同周期重复生成（UNIQUE uk_rpt_once）
-- 用例 10：授权角色非法 MINISTER（CHECK ck_grant_role）

-- 1
INSERT INTO rpt_report_template (template_id, template_code, template_name, org_id,
  stat_dimension, stat_metric, period_type) VALUES
  (9901, 'RPT-BAD-00001', '非法维度', 1, 'SETTLEMENT', 'RES_STOCK', 'DAILY');

-- 2
INSERT INTO rpt_report_template (template_id, template_code, template_name, org_id,
  stat_dimension, stat_metric, period_type) VALUES
  (9902, 'RPT-BAD-00002', '非法指标', 1, 'REGION', 'SALARY', 'DAILY');

-- 3
INSERT INTO rpt_report_template (template_id, template_code, template_name, org_id,
  stat_dimension, stat_metric, period_type) VALUES
  (9903, 'RPT-BAD-00003', '非法周期', 1, 'REGION', 'RES_STOCK', 'YEARLY');

-- 4 编号与既有 9101 重复
INSERT INTO rpt_report_template (template_id, template_code, template_name, org_id,
  stat_dimension, stat_metric, period_type) VALUES
  (9904, 'RPT-20261202-00001', '重复编号', 1, 'REGION', 'RES_STOCK', 'DAILY');

-- 5 周期倒置
INSERT INTO rpt_report (report_id, template_id, org_id, period_start, period_end,
  trigger_mode, file_path) VALUES
  (9905, 9101, 1, '2024-02-01 00:00:00', '2024-01-01 00:00:00', 'AUTO', 'x.csv');

-- 6 非法触发方式
INSERT INTO rpt_report (report_id, template_id, org_id, period_start, period_end,
  trigger_mode, file_path) VALUES
  (9906, 9101, 1, '2024-05-01 00:00:00', '2024-06-01 00:00:00', 'CRON', 'x.csv');

-- 7 MANUAL 缺操作人
INSERT INTO rpt_report (report_id, template_id, org_id, period_start, period_end,
  trigger_mode, file_path) VALUES
  (9907, 9101, 1, '2024-06-01 00:00:00', '2024-07-01 00:00:00', 'MANUAL', 'x.csv');

-- 8 模板不存在
INSERT INTO rpt_report (report_id, template_id, org_id, period_start, period_end,
  trigger_mode, file_path) VALUES
  (9908, 9999, 1, '2024-07-01 00:00:00', '2024-08-01 00:00:00', 'AUTO', 'x.csv');

-- 9 与 9201 同模板同周期
INSERT INTO rpt_report (report_id, template_id, org_id, period_start, period_end,
  trigger_mode, file_path) VALUES
  (9909, 9101, 1, '2024-01-01 00:00:00', '2024-02-01 00:00:00', 'AUTO', 'x.csv');

-- 10 授权角色非法
INSERT INTO rpt_template_grant (template_id, role_code, can_download) VALUES
  (9101, 'MINISTER', 1);

-- 行数应保持 5 / 7 / 4
SELECT (SELECT COUNT(*) FROM rpt_report_template) AS tpl,
       (SELECT COUNT(*) FROM rpt_template_grant)  AS grants,
       (SELECT COUNT(*) FROM rpt_report)          AS reports;
