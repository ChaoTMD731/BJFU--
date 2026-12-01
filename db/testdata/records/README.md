# 松山 ERA5-Land 正式导入 · 验收日志

> 本目录存放**部署机上真实执行**的两次导入输出，供复核与答辩举证。
> 脚本：`db/testdata/import_era5_songshan.py`　数据：`data/raw/era5_songshan_2022_2024.csv`（不入 Git，见 `.gitignore`）

## 1 执行环境

| 项 | 值 |
| --- | --- |
| 执行机 | `DESKTOP-4T587MN`（部署机 / 团队主库所在机） |
| 操作系统 | Windows 11 |
| DBMS | MySQL 8.0.36，实例 `127.0.0.1:3307`，datadir `D:\lincao\mysql-master` |
| 库名 | `lincao` |
| 迁移版本 | `V001`（共享内核）+ `V010`（env_monitor_data），13 表 + 4 视图 |
| 输入文件 | `era5_songshan_2022_2024.csv`，26,304 行 |
| 输入 SHA-256 | `6d1c74e066962aecdf38d6ff2db726cb681879db6be6fc4f8d571801b87022fa` |
| 雪花节点 | `--snowflake-node 1` |

## 2 两次执行结果

| 轮次 | 日志文件 | expected | actual | inserted | already_present | RH 截断 |
| --- | --- | --- | --- | --- | --- | --- |
| **首跑** | `01-first-run.json` | 52,608 | 52,608 | **52,608** | 0 | 0 |
| **重跑** | `02-rerun.json` | 52,608 | 52,608 | **0** | 52,608 | 0 |

**验收口径**：首跑写入 52,608 条（26,304 小时 × 2 个测点），重跑新增 0 条 → 幂等成立。

## 3 落库校验

```sql
SELECT source_type, COUNT(*) AS rows_cnt, MIN(collect_at) AS min_t,
       MAX(collect_at) AS max_t, COUNT(DISTINCT sensor_id) AS sensors
FROM env_monitor_data GROUP BY source_type;
```

```
source_type  rows_cnt  min_t                max_t                sensors
REANALYSIS    52608    2022-01-01 00:00:00  2024-12-31 23:00:00  2
```

- 时间窗口与任务约定一致（2022–2024，UTC，整点）
- 两个测点：`sensor 404`（TEMP）、`sensor 405`（HUMIDITY）
- 区域快照：`region_id = 201`（松山保护区·东沟片区）
- 数据标签：`REANALYSIS`（真实 CDS 数据；隔离演练的 `SIMULATED` 已在清库后移除）

## 4 复现命令

```powershell
# 前置：3307 已起且已应用 V001/V010
powershell -File ops/windows/start-db.ps1 -Repo .

# 首跑（会写入）
python db/testdata/import_era5_songshan.py data/raw/era5_songshan_2022_2024.csv `
  --source-type REANALYSIS --apply --snowflake-node 1 `
  --mysql "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" `
  --host 127.0.0.1 --port 3307 --user root --database lincao

# 重跑（应输出 inserted=0）
# 同上命令再执行一次
```

## 5 回滚

```sql
TRUNCATE TABLE env_monitor_data;   -- 仅清空事实表，不动结构与种子
```
回滚后重跑首跑命令即可恢复（约 10 秒）。

## 6 与本目录的关系

`data/raw/*.csv` 与 `*.zip` 体积较大，按 `.gitignore` **不入 Git**；
本目录只保留**执行结果的 JSON** 与输入文件的 SHA-256，保证"日志可复核、原始数据不入库"。

## 7 执行说明（与交接文档的差异）

- 交接文档要求用 `--defaults-extra-file` 传入 MySQL 客户端选项文件；部署机上 `root` 无口令，
  因此实际用 `--user root` 直连（`127.0.0.1:3307`，仅本机监听）。
- 输入 CSV 直接取自仓库内 `docs/分工/数据调研/成员1/era5_songshan_2022_2024.csv`，
  与 `data/raw/` 副本 SHA-256 一致（`6d1c74e0…22fa`）。
- 两份文件名按交接文档约定命名为 `01-first-run.json` / `02-rerun.json`，便于对照回传。
- ⚠ 安全遗留：`root` 空口令仅适用于本机开发库；若要对外开放或长期运行，应新建带口令的
  `lincao_app` 账号并收回 root 远程能力。
