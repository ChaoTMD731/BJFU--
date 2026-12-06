# temp 分支前端依赖对照表

> 分析对象：`origin/temp`（Codex 交付的工作台前端）
> 分析方法：逐个读取 `web/src/api/client.ts`、`web/src/api/types.ts` 与实际页面调用
> 目的：搞清楚"这套前端到底依赖哪些接口和字段"，判断哪些 main 已有、哪些只在 temp 上

---

## 1 接口依赖

| # | 前端调用 | 位置 | main 有吗 | temp 有吗 | 结论 |
| --- | --- | --- | --- | --- | --- |
| 1 | `POST /api/v1/auth/login` | `client.ts: login` | ✅ | ✅ | 直接可用 |
| 2 | `GET /api/v1/auth/me` | `client.ts: me` | ✅ | ✅ | 直接可用 |
| 3 | `GET /api/v1/core/regions` | 区域列表 / 我管护片区 | ✅ | ✅ | 直接可用（支持 `regionType`/`keyword`） |
| 4 | `GET /api/v1/env/monitor-data` | 监测页（含趋势） | ✅ | ✅ | 直接可用（`regionId/sensorId/from/to/page/size`） |
| 5 | `GET /api/v1/rpt/templates` | 统计报表 | ✅ | ✅ | 直接可用 |
| 6 | `GET /api/v1/rpt/reports` | 统计报表 | ✅（缺 `canRead` 字段） | ✅ | **字段差异**，见 §2 |
| 7 | `GET /api/v1/rpt/reports/{id}/content?page=` | 报告正文阅读 | ❌ | ✅ | 只在 temp 分支实现 |
| 8 | `GET /api/v1/platform/accounts` | 账号管理 | ❌ | ✅ | 只在 temp 分支实现 |
| 9 | `PUT /api/v1/platform/accounts/{id}/status` | 账号启停 | ❌ | ✅ | 只在 temp 分支实现 |

**小结**：9 个调用里，**5 个 main 已有**、1 个字段有差异、**3 个只在 temp**。

---

## 2 字段依赖（与 main 的差异）

| 前端类型 | 用到的字段 | main 返回 | 差异 |
| --- | --- | --- | --- |
| `Region` | `regionId/regionCode/regionName/regionType/orgId/longitude/latitude/areaHa/isActive` | 全有（`areaHa` 可空） | 无 |
| `MonitorData` | `dataId/sensorId/regionId/collectAt/metricValue/dataStatus/sourceType` | 全有 | 无 |
| `RptTemplate` | 8 个字段 | 全有 | 无 |
| `RptReport` | 含 **`canRead: boolean`** | **没有** | temp 的后端为报告正文授权加了这一列 |
| `ManagedAccount` | `accountId/accountName/orgName/roleCodes/active` | 无此接口 | 依赖 `v_platform_account_directory` 视图（V002） |
| `ReportContent` | `source/note/columns/rows/csv/hasNext` | 无此接口 | 依赖 `v_rpt_template_reader`（V051） |

---

## 3 页面侧的隐性依赖（比接口更重要）

| 页面 | 现在怎么取数 | 问题 | 明天怎么改 |
| --- | --- | --- | --- |
| 监测趋势（`MonitorTrends`） | 先拉 `size=1` 的**最新一条**确定时间终点，再按窗口拉明细，**在浏览器里算趋势/极值** | ① 数据窗口靠"最新一条"推断，新数据一进来窗口就漂；② 超过 300 条只能"按当前页统计"；③ 与报表口径可能不一致 | 接 P0-3 `/env/statistics` 桶级聚合 |
| 我的管护片区（`RegionMap`） | 用本地 `regionBoundaries.ts` + `songshan-relief.json/webp` 画示意地形 | 边界是**前端硬编码**，不是数据；四个片区形状无法与数据库对上 | 接 P0-1 边界接口；本地文件退化为离线兜底 |
| 设备打点 | **没有实现** | `core_device` 无坐标，打不了点 | 接 P0-2 设备清单（含坐标） |
| 统计报表 | 模板 + 记录 + 正文三段 | `canRead` 与正文接口依赖 temp 后端 | 决定是否把这两个接口并入 main |

---

## 4 结论与建议

1. **接口层面**：temp 的 3 个新接口（报告正文、账号列表、账号启停）质量不错，且有 V002/V051 与测试支撑，
   **建议并入 main**；否则前端每次都要跟 `temp` 分支走，主线永远合不进去。
2. **字段层面**：`RptReport.canRead` 建议正式登记进契约（它是"授权查看"的直观表达）。
3. **数据层面**：temp 前端的"边界硬编码 + 设备无点"正是 P0-1/P0-2 要解决的；
   边界补上后，`regionBoundaries.ts` 可退化为**离线兜底**（断网演示时仍能画）。
4. **趋势算法**：temp 在浏览器里算统计，**必然与报表口径打架**。P0-3 是唯一正解，应在明天的第一优先级。
5. **两套前端的取舍**：以 temp 的工作台为 UI 主线（功能更全），
   以 `feat/web-skeleton` 为最小回归基线（新人/新 AI 先跑它确认环境）。

---

## 5 明天要问 temp 作者（或读代码确认）的三个问题

| # | 问题 | 为什么重要 |
| --- | --- | --- |
| 1 | 地图用的是**本地 GeoJSON** 还是准备接接口？ | 决定 P0-1 的返回格式（GeoJSON 字符串 vs Feature 数组） |
| 2 | 趋势图的"时间终点"是取最新数据，还是允许用户自选？ | 决定 P0-3 是否需要 `latestAt` 之类的辅助字段 |
| 3 | 报告正文是**在线重算**为主，还是等归档文件？ | 决定 P2-10 是"文件下载"还是"在线渲染 + 可选下载" |
