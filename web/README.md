# web —— 智慧林草系统前端（Vite + React 18 + TypeScript + Ant Design）

> 本目录属于**客户端/前端**交付物，归属见 `.github/CODEOWNERS`（`/web/`）。
> 接口契约以 `docs/api/openapi.yaml` 为准；**不得发明契约里没有的接口或字段**。

> 详细交接包（接口样本、任务清单、验收标准、启动提示词）见 `docs/web/前端交接说明.md`。

## 1 快速开始

```bash
cd web
pnpm install
pnpm dev          # http://127.0.0.1:5173
```

开发期由 Vite 代理把 `/api`、`/actuator` 转发到后端 `http://127.0.0.1:8080`（见 `vite.config.ts`），
因此**不需要**改后端 CORS。

后端启动（另一个终端，仓库根目录）：

```bash
java -Duser.timezone=UTC -jar apps/api/target/lincao-api-0.1.0.jar
```

演示账号（口令 `Passw0rd!`）：

| 账号 | 角色 | 组织路径 | 能看到 |
| --- | --- | --- | --- |
| `admin` | SYS_ADMIN | `/1/` | 全部 4 个区域 |
| `wangRanger` | RANGER | `/1/2/` | 只有 2 个区域 |
| `dataAdmin` | DATA_ADMIN | `/1/` | 全部 |

## 2 已完成（骨架）

| 文件 | 作用 |
| --- | --- |
| `src/api/client.ts` | fetch 封装：Bearer 注入、401 清登录态并回调、统一错误体解析 |
| `src/api/types.ts` | 与 openapi 契约一致的 DTO 类型 |
| `src/auth.ts` | token 与账号画像的 localStorage 读写 |
| `src/pages/Login.tsx` | 登录页（含错误提示） |
| `src/pages/Regions.tsx` | 区域列表（表格） |
| `src/pages/Monitor.tsx` | 监测数据（按传感器查询 + 表格） |
| `src/pages/Reports.tsx` | 报表模板 + 生成记录 |
| `src/App.tsx` | 登录态切换 + 顶栏导航 + 页面路由 |

## 3 待办（后续接手者从这里继续）

1. **监测数据曲线**：用 `@ant-design/plots` 或 `echarts` 画 24h 温度/湿度曲线（新增依赖需在 PR 说明）。
2. **区域筛选与分页**：目前固定取 50 条，需接 `page/size/regionType/keyword` 参数。
3. **报表下载**：`rpt_report.file_path` 转成下载链接（后端暂无文件服务，需先定方案）。
4. **错误边界与加载骨架**：目前只有 Alert + Table loading。
5. **Electron 壳**：`apps/desktop/` 仍是 `.gitkeep`，主进程作 BFF 的方案见 `docs/adr/`。

## 4 约束（PR 会被打回的红线）

- 只改 `web/` 下的文件；**不得改** `apps/api/`、`db/`、`docs/api/`（契约变更走 PR + 组长确认）。
- 不进 Git：`node_modules/`、`dist/`（已在根 `.gitignore`）。
- 不硬编码后端地址：用 `VITE_API_BASE`（默认走 Vite 代理）。
- 不把 token 打到 URL 或日志里。
- 新增第三方依赖必须在 PR 描述里写明理由（AGENTS.md §5）。
