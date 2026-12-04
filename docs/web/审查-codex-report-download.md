# 审查：`codex/report-download`（ed66138）

> 审查对象：`origin/codex/report-download` @ `ed66138`（前端工作台 + 报表归档下载 + 地图/统计接入）
> 审查方式：**静态审查 + 构建 + 真实后端运行时验证**（后端 `127.0.0.1:8080`，演示库 3307）
> 审查日期：2026-12-03　审查人：组长

---

## 0 结论

**建议合入，但必须改两个前置项**：

| 级别 | 事项 | 处理 |
| --- | --- | --- |
| **P1** | 分支的 `docs/api/**` 落后于 `feat/demo-data`，直接 merge 会**删掉 183 行 openapi 并丢 `paths/geo.yaml`** | 合并时 `docs/api/**` 取 `feat/demo-data`，只取分支的 `web/**` |
| **P1** | 「有阅读权、无下载权」的用户点正文会看到「当前服务尚未开放报告正文」 | 文案改为「正文接口待合入」，或在第二组合入前隐藏该入口 |

其余为改进项，不阻塞合入。

---

## 1 验证过程（不是只看代码）

### 1.1 构建

```
tsc -b            → exit 0
vite build        → ✓ 1485 modules，11.96s
dist/index.js     → 936.41 kB（gzip 299.37 kB）
```

无新增依赖（仍只有 `react` / `antd` / `vite` / `typescript`）。

### 1.2 运行时（真实后端 + 演示库）

启动 `vite`（代理指向 8080），按真实账号走查：

| 步骤 | 实测结果 |
| --- | --- |
| dataAdmin 登录 → 统计报表 → 各期报告 | 4 条记录；9201/9202 显示「查看正文」「下载 CSV」；9203 显示「当前角色无下载授权」；**9204 显示「报告已过期」且无下载按钮** |
| 点击 9202「下载 CSV」 | 发出 `GET /api/v1/rpt/reports/9202/download`，blob 落地 |
| 管护片区（dataAdmin） | 4 个片区；边界标注「示意边界 · v1 · 精度约 500 m」；设备点位含 `℃`/`%` 单位与「虚拟气象格点」标记；地形归属 Copernicus GLO-30 |
| 查看该片区监测 | 24 桶、覆盖 `2024-12-31 00:00–23:00`、有效 24、应采 `1 / 1`、缺测 0；明细与统计一致 |

**说明**：以上数字与我们后端实测一致（727 桶场景、17 应采场景在前一轮已单独验证），说明前端确实吃到了 `canRead/canDownload/fileState` 与桶级字段，而不是自己算的。

---

## 2 做得对的地方（值得保留）

1. **展示态与安全态分离**：`canDownload === true` 才渲染按钮；`canDownload === false` 用 `fileState` 决定文案（已过期 / 归档文件不可用 / 未生成 / 无授权）。点击后仍会收到并展示后端 410/409 的错误消息——没有把前端当安全边界。
2. **不自行按组织过滤**：`orgPath` 只出现在 `auth.ts` 的类型里，页面内无过滤逻辑（符合契约"服务端控制范围"）。
3. **下载实现干净**：`Accept: text/csv`、从 `Content-Disposition` 解析文件名、`URL.createObjectURL` + 临时 `<a>`、`AbortController` 取消、401 统一清会话；token 不落 URL、不写 console。
4. **空桶断点**：`avgValue == null` 断线，桶区间用 `max/min` 与查询窗口裁剪——正好匹配我们新定的"非整桶按整点计数"口径。
5. **GeoJSON 双格式兼容**：`geometryPath` 同时吃 `Feature` 和裸 `geometry`，`properties.regionId` 与 `regionId` 都校验，容错得当。

---

## 3 问题清单

### P1-1 契约文件冲突（合入必改）

分支基于 `c63383e`（main），其 `docs/api/openapi.yaml` 不含：
- `paths/geo.yaml`（边界/设备/统计三条路径）
- `rpt/reports/{reportId}/download`
- `RptReportItem` 的 `canDownload/fileState/generatedAt`

`git diff origin/feat/demo-data..origin/codex/report-download -- docs/api` 显示会 **-183 行**。

**处理**：合并时 `docs/api/**` 以 `feat/demo-data` 为准（保留 `platform.yaml` 与 `ADR-0005`，它们是新增文件，不冲突）。

### P1-2 正文入口的降级文案

`ReportReader` 在 `/content` 返回 `COMMON_0404` 且 `canDownload !== true` 时抛
「当前服务尚未开放报告正文」。对"只有阅读权"的用户，这是**预期行为**（正文接口在 `temp`，未合入主线），
但文案会让人以为是缺陷。

**建议**：改为「正文接口将在下一版开放（当前可查看归档 CSV 的用户请用下载）」，
或在能力缺失时直接隐藏「查看正文」按钮。

### P2-1 单包 936 kB

`import()` 按路由拆分（地图/报表各一块），首屏只需登录 + 基础布局。目标：首屏 < 300 kB。

### P2-2 `Accounts` 页在主线不可用

主线还没有 `/platform/accounts`，该页会落到 404 错误态。
**建议**：导航按「接口能力探测」或环境变量开关隐藏；第二组合入后再放开。

### P2-3 三个字段仍为 optional

`types.ts` 里 `canDownload?`、`fileState?`、`generatedAt?` 是可选的，并配了「当前服务未提供下载状态」兜底。
契约冻结后建议改为**必填**，删掉兜底分支，避免掩盖后端回归。

### P3 小项

| # | 位置 | 建议 |
| --- | --- | --- |
| P3-1 | `ReportActions.download` | `URL.revokeObjectURL` 固定 1s，大文件可能过早；改为 60s 或 `beforeunload` 统一释放 |
| P3-2 | `reportCsv.previewCsv` | 手写解析器，建议补用例：引号内逗号、引号内换行、CRLF 混合、BOM、末行无换行 |
| P3-3 | 整体 | 无任何前端测试；至少给 `previewCsv`、`downloadStatus`、`geometryPath` 加单测（vitest） |

---

## 4 合并操作建议（照着做即可）

```bash
git checkout -b merge/codex-report-download feat/demo-data
git merge --no-ff origin/codex/report-download
# 冲突时：
#   docs/api/**         → 取 feat/demo-data（ours）
#   web/**              → 取分支（theirs）
#   其它 docs/**        → 保留两边（ADR-0005、账号管理与报告阅读、handoff 均为新增文件）
git checkout --ours docs/api
git add -A && git commit
```

合并后必须回归：

| 检查 | 期望 |
| --- | --- |
| `redocly lint docs/api/openapi.yaml` | 通过，且仍含 `/download`、`geo.yaml` 三路径 |
| `tsc -b && vite build` | 通过 |
| 报表页（dataAdmin / admin） | 9201 可下载；9204「报告已过期」 |
| 地图 + 监测 | 4 片区、设备点位、24 桶趋势 |
| `/platform/accounts`（主线无此接口） | 页面优雅降级，不白屏 |

---

## 5 一句话

**前端这版可以合**：字段用法、权限边界、空态与断点都对齐了契约；
真正要小心的是**文档/契约文件的合并方向**，别让旧 openapi 把新契约覆盖掉。
