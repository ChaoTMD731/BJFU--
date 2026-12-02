-- 灾害预警域脏数据用例（预期全部被拒绝）
-- 用法：mysql --force ... < 02_warn_dirty_cases.sql
-- 期望：10 条语句全部报错，五张表行数不变（12/24/12/15/11）。
-- 每条用例注明"应由哪个约束/触发器拒绝"，便于答辩时逐条演示。

-- 用例 1：同一规则 + 同一区域 + 同一小时重复触发（UNIQUE uk_warn_dedup）
--         7201 已占用 (7001, 201, 2026120110)，这里 10:45 仍在同一小时桶
INSERT INTO warn_record (warn_id, warn_code, rule_id, region_id, org_id, triggered_at,
                         hazard_type, warn_level, content, handle_status)
VALUES (9901, 'WRN-XXX-99901', 7001, 201, 2, '2026-12-01 10:45:00', 'FIRE', 'SEVERE', '同小时重复触发', 'PENDING');

-- 用例 2：使用已停用的规则产生新预警（触发器 trg_warn_record_bi）
--         7008 的 is_active = 0
INSERT INTO warn_record (warn_id, warn_code, rule_id, region_id, org_id, triggered_at,
                         hazard_type, warn_level, content, handle_status)
VALUES (9902, 'WRN-XXX-99902', 7008, 201, 2, '2026-12-02 20:00:00', 'FIRE', 'GENERAL', '停用规则仍触发', 'PENDING');

-- 用例 3：组织归属与区域归属不一致（触发器 trg_warn_record_bi）
--         区域 201 属于 org 2，这里故意填 org 3
INSERT INTO warn_record (warn_id, warn_code, rule_id, region_id, org_id, triggered_at,
                         hazard_type, warn_level, content, handle_status)
VALUES (9903, 'WRN-XXX-99903', 7001, 201, 3, '2026-12-02 21:00:00', 'FIRE', 'SEVERE', '组织归属错误', 'PENDING');

-- 用例 4：规则不存在（外键 fk_warn_rule）
INSERT INTO warn_record (warn_id, warn_code, rule_id, region_id, org_id, triggered_at,
                         hazard_type, warn_level, content, handle_status)
VALUES (9904, 'WRN-XXX-99904', 9999, 201, 2, '2026-12-02 22:00:00', 'FIRE', 'SEVERE', '规则不存在', 'PENDING');

-- 用例 5：通知渠道非法（CHECK ck_notify_channel）
--         任务书只允许短信/系统消息两种，这里填 EMAIL
INSERT INTO warn_notification (notify_id, warn_id, person_id, channel, recv_status)
VALUES (9905, 7201, 105, 'EMAIL', 'PENDING');

-- 用例 6：通知重复（UNIQUE uk_notify_once）——同一预警+同一人+同一渠道
INSERT INTO warn_notification (notify_id, warn_id, person_id, channel, recv_status)
VALUES (9906, 7201, 102, 'SYSTEM', 'PENDING');

-- 用例 7：处理人不是触发时刻该区域负责人（触发器 trg_warn_record_bu）
--         105 陈监管不属于区域 201 的负责人
UPDATE warn_record SET handle_status = 'PROCESSING', handler_id = 105 WHERE warn_id = 7201;

-- 用例 8：已结案预警重新打开（触发器 trg_warn_record_bu）
UPDATE warn_record SET handle_status = 'PROCESSING' WHERE warn_id = 7208;

-- 用例 9：非法预警级别（CHECK ck_rule_level）
INSERT INTO warn_rule (rule_id, rule_code, rule_name, org_id, hazard_type, warn_level, is_active)
VALUES (9909, 'WRN-R-XXX-99909', '非法级别规则', 2, 'FIRE', 'SUPER_HIGH', 1);

-- 用例 10：公众反馈标记转办但未填转办目标（CHECK ck_pub_convert）
INSERT INTO public_report (report_id, report_code, org_id, report_type, description, report_status, reviewed_by)
VALUES (9910, 'PUB-XXX-99910', 2, 'FIRE', '转办状态与目标不一致', 'CONVERTED', 101);

-- 用例 11（补充）：篡改预警事实字段 triggered_at（触发器 trg_warn_record_bu）
UPDATE warn_record SET triggered_at = '2026-12-01 09:00:00' WHERE warn_id = 7201;

-- 用例 12（补充）：公众反馈坐标越界（CHECK ck_pub_lon）
INSERT INTO public_report (report_id, report_code, org_id, longitude, latitude, report_type, description)
VALUES (9912, 'PUB-XXX-99912', 2, 200.0000000, 40.0000000, 'FIRE', '经度越界');
