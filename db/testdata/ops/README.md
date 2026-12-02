# 设备运维域测试数据

> 只用于本地或隔离测试库，**不参与 CI**（CI 只跑 `db/migrations` 与 `db/seed`）。
> 契约见 `docs/db/设备运维-契约.md`。

## 文件

| 文件 | 内容 | 行数/条数 |
| --- | --- | --- |
| `01_ops_testdata.sql` | 6 台设备 × 24 小时连续状态序列、12 条维护记录 | 状态 144、维护 12 |
| `02_ops_dirty_cases.sql` | 9 条脏数据，预期全部被拒绝 | 9 个用例 |
| `gen_ops_testdata.py` | 生成 `01_ops_testdata.sql` 的脚本 | — |

告警不在脚本里写死：装载 144 条状态后，由触发器 `trg_ops_status_ai` 按"正常 → 故障/离线"的跃迁自动生成 **10 条**。

## 用法

```bash
# 1) 建库并执行迁移（顺序不能换）
mysql -uroot -e "DROP DATABASE IF EXISTS lincao; CREATE DATABASE lincao CHARACTER SET utf8mb4;"
for f in db/migrations/V001__core.sql db/migrations/V010__env.sql db/seed/V090__seed.sql db/migrations/V040__ops.sql; do
  mysql -uroot lincao < "$f"
done

# 2) 装载测试数据
mysql -uroot lincao < db/testdata/ops/01_ops_testdata.sql

# 3) 核对行数：期望 144 / 12 / 10
mysql -uroot lincao -e "SELECT (SELECT COUNT(*) FROM ops_device_status) 状态,
                               (SELECT COUNT(*) FROM ops_maintenance) 维护,
                               (SELECT COUNT(*) FROM ops_status_alert) 告警;"

# 4) 脏数据用例：逐条执行，每条都应报错
mysql -uroot --force lincao < db/testdata/ops/02_ops_dirty_cases.sql
```

`01_ops_testdata.sql` 开头会 `DELETE` 本域三张表，可重复执行。

## 期望结果

| 用例 | 拒绝者 |
| --- | --- |
| 电量 150% | `ck_sts_battery` |
| 非便携设备（301）填电量 | 触发器 `trg_ops_status_bi` |
| 同一设备同一小时重复 | `uk_sts_device_time` |
| 状态填 `BROKEN` | `ck_sts_run` |
| 维护完成早于开始 | `ck_mnt_time` |
| 维护开始早于派单 | `ck_mnt_plan` |
| 维护前状态与最近状态不一致 | 触发器 `trg_ops_mnt_bi` |
| 更换缺 `after_status` | `ck_mnt_replace` |
| 维护编号重复 | `uk_mnt_code` |

## 重新生成

```bash
python db/testdata/ops/gen_ops_testdata.py > db/testdata/ops/01_ops_testdata.sql
```

改 `BASE`、`PLAN` 与维护记录列表即可调整时间窗与状态序列；生成脚本里的 `before_status` 必须与状态序列一致，否则装载时会被触发器拒绝。
