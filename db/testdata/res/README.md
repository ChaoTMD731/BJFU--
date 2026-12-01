# `db/testdata/res/` 资源管理域测试数据

> 依赖 `db/seed/V090__seed.sql` 的区域 201–204 与人员 106；先执行 `V001 → V010 → V090 → V030`。
> 数据口径与约束见 [`docs/db/资源管理-契约.md`](../../../docs/db/资源管理-契约.md)。

## 1 文件

| 文件 | 内容 | 期望 |
| --- | --- | --- |
| `01_res_seed.sql` | 12 条资源（6 树木 + 6 草地）+ 16 条变动 | 两表各 ≥10；可重复执行 |
| `02_res_dirty_cases.sql` | 16 条脏数据/越权操作 | **全部报错**；见 §3 |

## 2 执行

```powershell
$m = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
Get-Content db/testdata/res/01_res_seed.sql -Raw -Encoding UTF8 |
  & $m --host=127.0.0.1 --port=3307 --user=root --default-character-set=utf8mb4 -t lincao
```

或在 Linux/CI：

```bash
mysql -h127.0.0.1 -uroot lincao < db/testdata/res/01_res_seed.sql
mysql -h127.0.0.1 -uroot lincao < db/testdata/res/01_res_seed.sql   # 幂等：计数不变
```

脚本用「临时表 + `INSERT ... SELECT ... WHERE NOT EXISTS`」按主键去重，不依赖 `INSERT IGNORE`，
因此第一次执行时约束错误不会被静默吞掉；第二次执行计数不变。

## 3 固定预期

### 3.1 计数

| 表 | 条数 |
| --- | --- |
| `res_resource` | 12（TREE 6 / GRASS 6） |
| `res_resource_change` | 16（INCREASE 12 / DECREASE 2 / UPDATE 2） |
| `v_res_change_detail` 的 `change_kind` | INCREASE 12 / DECREASE 2 / MIGRATE 1 / STATUS_UPDATE 1 |

### 3.2 区域存量（`v_res_region_stock`）

| region_id | tree_quantity（棵） | grass_area_ha（公顷） | resource_count |
| --- | --- | --- | --- |
| 201 | 2600 | 3.20 | 4 |
| 202 | 0 | 39.75 | 3 |
| 203 | 1670 | 0.00 | 3 |
| 204 | 0 | 25.10 | 2 |

> 201 的 3.20 公顷来自 1007 迁入；202 的 39.75 = 11.00 + 8.75 + 20.00；203 的 1670 = 950 + 300 + 420。

### 3.3 脏数据用例（`02_res_dirty_cases.sql`，`--force` 执行）

| # | 用例 | 期望错误 |
| --- | --- | --- |
| 1–3 | TREE 填面积 / TREE 两列都空 / GRASS 把面积填进数量列 | `3819 ck_res_unit_exclusive` |
| 4 | `resource_type='SHRUB'` | `3819 ck_res_type` |
| 5 | `growth_status='OLD'` | `3819 ck_res_growth` |
| 6 | 草地面积为负 | `3819 ck_res_area` |
| 7 | 资源编号重复 | `1062 uk_res_code` |
| 8–9 | 区域/组织不存在 | `1452 fk_res_*` |
| 10 | `change_type='CREATE'` | `3819 ck_rc_change_type` |
| 11 | INCREASE 但数量减少 | `3819 ck_rc_inc` |
| 12 | UPDATE 却改数量 | `3819 ck_rc_stock_flat` |
| 13 | TREE 变动填面积 | `3819 ck_rc_unit_exclusive` |
| 14 | 变动原因为空白 | `3819 ck_rc_reason` |
| 15 | `UPDATE res_resource_change` | `1644 RES_APPEND_ONLY` |
| 16 | `DELETE FROM res_resource_change` | `1644 RES_APPEND_ONLY` |

## 4 批量更新 100 条的最小模板

> 完整规则见契约 §6。要点：一个事务；`SELECT ... FOR UPDATE` 取 before；一条多行 INSERT 写变动；一条 UPDATE 改台账；失败全回滚。

```sql
START TRANSACTION;

-- 1) 建临时表承接 before 快照；INSERT ... SELECT ... FOR UPDATE 会锁住选中的台账行
CREATE TEMPORARY TABLE tmp_res_batch (
  resource_id BIGINT PRIMARY KEY,
  org_id BIGINT NOT NULL,
  resource_type VARCHAR(8) NOT NULL,
  quantity INT NULL,
  area_ha DECIMAL(12,2) NULL,
  growth_status VARCHAR(12) NOT NULL,
  region_id BIGINT NOT NULL
);

INSERT INTO tmp_res_batch
SELECT resource_id, org_id, resource_type, quantity, area_ha, growth_status, region_id
FROM res_resource
WHERE resource_id IN (1001, 1002 /* ... 共 100 个 ... */)
  AND growth_status <> 'MATURE'
ORDER BY resource_id
FOR UPDATE;

-- 2) 一条多行 INSERT：N 条流水共享同一个 batch_id
--    演示用 UUID_SHORT() 生成主键；生产由应用生成雪花 ID（不要用 0/自增）。
INSERT INTO res_resource_change
  (change_id, resource_id, org_id, resource_type, change_type, change_reason,
   quantity_before, quantity_after, area_before_ha, area_after_ha,
   growth_before, growth_after, region_before, region_after,
   changed_at, operator_id, batch_id)
SELECT
  UUID_SHORT(), b.resource_id, b.org_id, b.resource_type, 'UPDATE', '批量更新生长状态',
  b.quantity, b.quantity, b.area_ha, b.area_ha,
  b.growth_status, 'MATURE', b.region_id, b.region_id,
  UTC_TIMESTAMP(), 106, 'BATCH-20261202-100'
FROM tmp_res_batch b;

-- 3) 一条 UPDATE 改台账（只改本批次锁定的行）
UPDATE res_resource r
JOIN tmp_res_batch b ON b.resource_id = r.resource_id
SET r.growth_status = 'MATURE', r.updated_at = UTC_TIMESTAMP();

DROP TEMPORARY TABLE tmp_res_batch;
COMMIT;
```
