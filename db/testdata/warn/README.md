# 灾害预警域测试数据说明

> 归属：成员3（张珂铭）@zkm0409　号段：`db/testdata/warn/`
> 依赖：`db/migrations/V001__core.sql`、`V010__env.sql`、`V020__warn.sql`、`db/seed/V090__seed.sql`

## 1 文件清单

| 文件 | 作用 | 可重复执行 |
| --- | --- | --- |
| `01_warn_testdata.sql` | 正常/边界数据（12 规则 + 24 条件 + 12 预警 + 11 公众反馈） | ✅ 先 DELETE 本域五表再插入 |
| `02_warn_dirty_cases.sql` | 脏数据用例 12 条，**预期全部报错** | ✅ 失败语句不落库，无残留 |

## 2 怎么跑

```powershell
# 正常数据（可连跑两遍验证幂等）
mysql -uroot -p lincao < db/testdata/warn/01_warn_testdata.sql

# 脏数据（必须加 --force，否则第一条报错就中断）
mysql --force -uroot -p lincao < db/testdata/warn/02_warn_dirty_cases.sql
# 期望输出 12 行 ERROR
```

## 3 数据规模与覆盖

| 表 | 条数 | 覆盖点 |
| --- | --- | --- |
| `warn_rule` | 12 | 3 种灾害类型 × 4 个级别；**1 条停用规则**（7008）用于验证"停用不再触发" |
| `warn_rule_condition` | 24 | 每规则 2 个原子条件；温度/湿度/土壤墒情三种指标；GE/LE 两种比较符 |
| `warn_record` | 12 | 3 种处理状态（4 PENDING / 3 PROCESSING / 4 CLOSED）+ 1 补充；覆盖 4 个区域；每条处于不同小时桶 |
| `warn_notification` | 15 | **全部由触发器自动生成**，不与预警手工配对 |
| `public_report` | 11 | 4 种状态（7 PENDING / 1 ACCEPTED / 2 REJECTED / 1 CONVERTED）；4 种类型；含 3 条匿名 |

## 4 脏数据用例对照表

| # | 用例 | 拦截它的约束/触发器 | 预期错误 |
| --- | --- | --- | --- |
| 1 | 同规则+同区域+同小时重复触发 | `UNIQUE uk_warn_dedup` | `ERROR 1062` |
| 2 | 用停用规则（7008）产生新预警 | `trg_warn_record_bi` | `ERROR 1644` |
| 3 | org_id 与 region.org_id 不一致 | `trg_warn_record_bi` | `ERROR 1644` |
| 4 | rule_id 不存在 | `fk_warn_rule` | `ERROR 1644`（触发器先报） |
| 5 | 通知渠道填 `EMAIL` | `CHECK ck_notify_channel` | `ERROR 3819` |
| 6 | 通知重复（同 warn+person+channel） | `UNIQUE uk_notify_once` | `ERROR 1062` |
| 7 | 处理人不是触发时刻该区域负责人 | `trg_warn_record_bu` | `ERROR 1644` |
| 8 | 已结案预警重新打开 | `trg_warn_record_bu` | `ERROR 1644` |
| 9 | 规则级别填 `SUPER_HIGH` | `CHECK ck_rule_level` | `ERROR 3819` |
| 10 | 公众反馈标 CONVERTED 但无转办目标 | `CHECK ck_pub_convert` | `ERROR 3819` |
| 11 | 篡改预警 triggered_at | `trg_warn_record_bu` | `ERROR 1644` |
| 12 | 公众反馈经度越界（200°） | `CHECK ck_pub_lon` | `ERROR 3819` |

## 5 验收命令

```sql
-- 行数
SELECT 'rule' t, COUNT(*) c FROM warn_rule
UNION ALL SELECT 'condition', COUNT(*) FROM warn_rule_condition
UNION ALL SELECT 'record', COUNT(*) FROM warn_record
UNION ALL SELECT 'notification', COUNT(*) FROM warn_notification
UNION ALL SELECT 'public', COUNT(*) FROM public_report;

-- 去重键自检（应为空）
SELECT rule_id, region_id, dedup_bucket, COUNT(*) c
  FROM warn_record GROUP BY 1,2,3 HAVING c > 1;

-- 通知覆盖一致性（应为 0）
SELECT COUNT(*) FROM (
  SELECT w.warn_id,
         (SELECT COUNT(*) FROM core_region_owner o
           WHERE o.region_id=w.region_id AND o.start_at<=w.triggered_at
             AND (o.end_at IS NULL OR o.end_at>w.triggered_at)) expect_cnt,
         (SELECT COUNT(*) FROM warn_notification n WHERE n.warn_id=w.warn_id) real_cnt
    FROM warn_record w) t
 WHERE expect_cnt <> real_cnt;
```
