# 证据截图目录

本目录存放 AI 日志与验证记录对应的证据截图。

## 1 存放路径

| 类型 | 路径 |
| --- | --- |
| 仓库内相对路径 | `docs/ai-log/evidence/` |
| 本机完整路径 | `D:\02_Daily_file\5_term\数据库\课程设计实验\大课设项目\docs\ai-log\evidence\` |
| 引用方式 | 日志与报告中写 `E11`（编号）即可，不写绝对路径 |

## 2 命名规范

```
E<两位编号>_<yyyyMMdd>_<环节码>-<简述>.<png>
例：E11_20261129_PHY-SHOW-CREATE-TABLE.png
    E12b_20261129_IMP-约束负例报错.png
```

- 编号与 `docs/ai-log/成员N.md` 中"证据与报告章节"列的编号一一对应；
- 一个编号下有多张时用 `E12a/E12b/E12c`；
- 文件名只用 ASCII 与短横线，避免中文路径在压缩包里出问题。

## 3 编号分段（按域分段，避免跨域挤占）

| 成员 | 证据编号段 |
| --- | --- |
| 筹备期 / 平台 | E01–E20 |
| 环境监测（env） | E21–E40 |
| 灾害预警（warn） | E41–E60 |
| 资源管理（res） | E61–E80（E61–E63 已被数据调研占用，实际从 E64 起用） |
| 设备运维（ops） | E81–E99 |

## 4 时间戳：老师的要求 vs 我们的做法

| 层级 | 要求 | 出处 |
| --- | --- | --- |
| **硬要求（老师）** | 截图 + 截图编号 + **用文字注明 DBMS 版本与执行时间** | 报告模板 §7.1、§7.2 表 7-3 |
| **硬要求（老师）** | 测试环境（DBMS 版本、数据量、硬件）必须写明；严禁编造耗时 | 任务书《系统的数据库实施和测试工作》 |
| **建议（本组自定）** | 终端里先执行 `Get-Date` 再跑命令，让截图**自带时间**；或让文件名带日期 | 本章 |

> 老师**没有**要求"截图中必须含可见时间戳"。我们建议自带时间，唯一理由是：一张没有时间的截图，无法证明它是这次跑出来的——而任务书明令禁止"事后补造"。
> **最低限度**：日志的"证据"列必须写清「执行时间 + DBMS 版本 + 机器」，这是模板 §7.1 的硬要求。

## 5 逐条采集清单（照着做，不用思考）

> 一共 **20 张图**：A 类 11 张（打开文件截图，约 20 分钟），B 类 9 张（跑命令截图，约 25 分钟）。
> 文件名规则见 §2；下表"存成"省略了后缀 `.png`。
>
> **称呼约定**：下文"模板"专指
> `下发资料\大课设（未分类）\1\01-智慧林草系统-小组课程设计报告模板（AI融合版）.docx`；
> "任务书"指同目录下的《2026 年任务书（AI 融合版）.docx》。

### 5.1 A 类：不用敲命令，打开文件就能截

| 编号 | 这张图证明什么 | 怎么截 | 存成 |
| --- | --- | --- | --- |
| E01a | 5 条业务线出自任务书 | 左：规范 §1.2 五条业务线速查；右：任务书 3.1 业务需求概述 | `E01a_20261129_REQ-业务线与指标` |
| E01b | 5 类角色出自任务书 | 左：规范 §1.3 五类角色与权限意图；右：任务书 3.2 业务有关的角色描述 | `E01b_20261129_REQ-五类角色` |
| E01c | 验收指标有出处 | 左：规范 §1.4 交付物与硬性验收指标；右：任务书 5. 课程设计主要要求 | `E01c_20261129_REQ-验收指标出处` |
| E02a | 模板表号跳号：3-2 之后直接是 3-4 | 打开模板，翻到 §3.2 表 3-2 与 §3.3 表 3-4（同一屏能看到两个编号） | `E02a_20261129_REQ-表号跳号` |
| E02b | 模板写着"任务书 3.1.1" | 截模板第三章开头"本章对应任务书 3.1.1"那一行 | `E02b_20261129_REQ-模板旧编号` |
| E02c | 任务书实际是 §4.1.x | 截任务书"物理设计须与第 4.1.3 节的约束一致"那一句 | `E02c_20261129_REQ-任务书实际编号` |
| E03 | 规范是可执行动作，不是照抄 | 截规范目录 +「允许/禁止的落地动作」表 | `E03_20261129_DOC-规范结构` |
| E04 | 日志模板补齐了老师 5 列的缺口 | 截模板「列映射」表 | `E04_20261129_DOC-列映射` |
| E05 | 选型有对比依据 | GitHub 打开 `adr/0001`，截「选项」对比表 | `E05_20261129_EXT-选型对比` |
| E08 | 传感器/设备分表有业务依据 | 左 `共享内核 §3`；右任务书两条线的编号字段 | `E08_20261129_CON-分表依据` |
| E14 | 文档体系能让新手上手 | 截 `docs/` 目录树 + README 文档索引 | `E14_20261129_DOC-文档结构` |

**两条不容易看懂的，说明如下**：

- **E04**：要回答"日志表是不是抄了老师那 5 列"。图里只需 `AI辅助设计日志模板.md` §0.3「列映射」那 10 行：
  老师的 5 列逐行都对应上了，另有 4 行"（无）"是新增列（编号/记录人/证据与报告章节/复核人），
  加上"采纳与理由"拆成两列 = 补掉 5 个缺口。一表两用，故一张图即证。
- **E08**：要回答"传感器和设备为什么建两张表、是不是乱拆"。图里放三处：
  左 = `共享内核-v1.0.md` §3 第 1 条裁决；右 = 任务书 3.1.1（"**传感器编号**…"）；
  再翻一页 = 任务书 3.1.4（"设备档案：**设备编号**…"+"设备编号为唯一标识，**关联**传感器等监测设备"）。
  两条线两套编号 + 官方用词是"关联"，即证明拆分依据来自任务书本身。

### 5.2 B 类：要跑命令，一条命令一张图

先敲 `Get-Date` 再跑，画面自带时间。

| 编号 | 这张图证明什么 | 用哪条命令 | 应当看到 |
| --- | --- | --- | --- |
| E06 | 部署约束来自实测 | ① | 16 核 / 31.7 GB / MySQL 8.0.36 / 网络类别 Public |
| E07 | 包体积估算有依据 | ② | 总计约 523 MB，mysqld.exe 约 51.7 MB |
| E09 | 区间连接用不上索引 | ③ | `type = ALL`（全表扫描） |
| E10 | 一人可负责多区域 | ④ | `203,204` |
| E11 | 用声明式约束替代触发器 | ⑤ | 复合外键 + 生成列 + `uk_dep_open` |
| E12a | 迁移/种子可重放、对象数量 | ⑥ | 重放无报错；12 表 / 4 视图 |
| E12b | 6 个约束真的拒绝脏数据 | ⑥ | 6 行 `ERROR`，含约束名 |
| E12c | as-of / 多角色查询正确 | ⑥ | `202` `201` `203,204` `702,703` `DATA_ADMIN,RANGER` |
| E13 | 契约与 compose 通过校验 | ⑦ | `Your API description is valid` + `exit=0` |

### 5.3 命令清单

```powershell
# ① E06 环境盘点
Get-Date
(Get-CimInstance Win32_Processor).NumberOfCores, (Get-CimInstance Win32_Processor).NumberOfLogicalProcessors
(Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory/1GB
Get-Service MySQL80 | Select-Object Status,Name
Get-NetConnectionProfile | Select-Object Name,NetworkCategory

# ② E07 体积实测
$m='C:\Program Files\MySQL\MySQL Server 8.0'
(Get-ChildItem $m -Recurse -File | Measure-Object Length -Sum).Sum/1MB
Get-ChildItem "$m\bin" -File | Sort-Object Length -Descending | Select-Object -First 3 Name,Length

# ③ E09 区间 JOIN 的执行计划（在测试库跑）
EXPLAIN SELECT AVG(m.metric_value) FROM env_monitor_data m
JOIN core_device_deployment d ON d.device_id=m.device_id
 AND m.collect_at>=d.start_at AND (d.end_at IS NULL OR m.collect_at<d.end_at);

# ④ E10 一人多区域
SELECT person_id, GROUP_CONCAT(region_id ORDER BY region_id)
FROM v_person_current_regions WHERE person_id=104;

# ⑤ E11 声明式约束
SHOW CREATE TABLE core_sensor\G
SHOW CREATE TABLE core_device_deployment\G

# ⑥ E12 全套验证（跑一次，依次截 E12a / E12b / E12c 三张）
#    脚本或手工按 docs/ai-log/成员1.md 的顺序执行

# ⑦ E13 契约与 compose 校验
npx --yes @redocly/cli@1 lint docs/api/openapi.yaml; echo "exit=$LASTEXITCODE"
npx --yes js-yaml ops/docker/docker-compose.yml | Select-Object -First 5
```


> 其余成员从 E21 起自行分配，同样登记到自己的日志"证据"列。

## 6 三条红线

1. **不准裁掉时间戳**（若该图本有）；
2. **不准拿旧图冒充新图**；
3. **不准 PS 改报错信息或数字**。

## 7 归档检查

- [ ] 编号连续、无重号、与日志一一对应
- [ ] 文件名符合 `E<nn>_<yyyyMMdd>_<环节码>-<简述>.png`
- [ ] 日志"证据"列已填编号 + 执行时间 + DBMS 版本
- [ ] 已 `git add` 并提交（不要只放本地）
