# AGENTS.md — AI 编码助手的项目规则

> 本文件是给 Claude / Codex / Copilot 等编码代理的**项目级约束**。
> 任何 AI 生成的代码进入本仓库前必须满足以下规则；违反者 PR 直接打回。
> 人类协作者同样适用。规则冲突时以本文件为准。

## 0 项目背景

智慧林草系统（数据库课程设计）。**模块化单体** Spring Boot + MySQL 8.0 + React/Electron 瘦客户端。
五个业务域：`env` 环境监测、`warn` 灾害预警、`res` 资源管理、`ops` 设备运维、`rpt` 统计分析；
共享内核 `core`（组织/区域/人员/设备/传感器/时态关系）与平台域 `platform`（账号/角色/审计）。

## 1 分层与依赖方向（硬规则）

```
controller → service → repository(Mapper) → MySQL
```

- **禁止反向依赖**：repository 不得调用 service；domain 不得依赖 Spring Web。
- **禁止跨域穿透**：模块之间只能调用对方 `service` 的公开接口，**不得 import 别域的 repository / Mapper**。
- **共享内核只读**：`core_*` 表只允许 `core` 包写入，其他域一律通过 `core` 的 service 读取。

## 2 目录即边界

| 目录 | 归属 | 谁能改 |
| --- | --- | --- |
| `apps/api/.../core/` `platform/` | 组长 | 仅 owner |
| `apps/api/.../env/` `warn/` `res/` `ops/` `rpt/` | 各域主责 | 仅 owner |
| `db/migrations/V0xx_*` | 号段 owner | 仅当段 owner；**已合并的迁移只增不改** |
| `db/seed/` | 组长 | 仅组长 |
| `docs/api/openapi.yaml` | 组长 | PR + 通知客户端负责人 |
| `docs/api/paths/<域>.yaml` | 各域 | 仅 owner |
| `docs/db/**` | 冻结版由组长维护 | 变更需 ADR |
| `web/` `apps/desktop/` | 客户端负责人 | 仅 owner |

## 3 十条硬规则

1. **SQL 只出现在 repository 层的 Mapper XML 或 `@Select/@Update` 注解里**。
   service/controller 中出现 `SELECT / INSERT / UPDATE / DELETE` 字符串 **视为违规**。
2. **禁止 ORM 自动建表**（`ddl-auto=none`）。一切 DDL 只能进 `db/migrations`，且必须可重复执行。
3. **Entity 不得直接作为接口返回值**。必须转 DTO；禁止把数据库字段裸奔到前端。
4. **所有 ID 在 JSON 中一律序列化为字符串**（雪花 ID 19 位，超出 JS 安全整数）。
   使用 `@JsonSerialize(using = ToStringSerializer.class)`；OpenAPI 里 `type: string`。
5. **时间统一 UTC**：数据库存 `DATETIME`（UTC 值）；接口传 ISO-8601 带 `Z`；**禁止**在服务端格式化成本地时间字符串。
6. **枚举用大写英文常量**（`FOREST` / `SENSOR` / `PRIMARY`），禁止魔法数字与中文字面量入参。
7. **新增表/字段/接口必须三件套同步**：`docs/db` 数据字典 + `db/migrations/V0xx` + `docs/api` 契约。缺一不合并。
8. **查询必须经 `@DataScope`** 注入组织范围（白名单：字典表、`sys_*`、`platform_*`）。
9. **不得修改他人已合并的迁移文件**。需要改动 → 新增一个迁移。
10. **跨域改动在 PR 标题标注 `[CROSS-DOMAIN]`**，并在 PR 里 @ 受影响的人。

## 4 提交信息与 AI 留痕

```
<类型>(<域>): <动作> [L-<域>-<序号>]

feat(core): 共享内核建表与视图 [L-CORE-01]
feat(env): 监测数据表与约束 [L-ENV-03]
fix(ops): 从库延迟超阈值时读降级 [L-OPS-07]
```

- 类型：`feat` `fix` `docs` `refactor` `test` `chore` `perf`
- 域名：`core` `platform` `env` `warn` `res` `ops` `rpt` `web` `ops-infra`
- **每次提交必须带 AI 日志编号**（没编号说明这次改动没有留痕，PR 会被打回）

## 5 禁止事项

- 提交 `.env`、数据库密码、任何 token / 密钥
  （例外：`ops/docker/` 下标注"仅本地开发"的容器默认口令可以入库，但禁止写入任何真实/生产口令）
- `git push --force` 到 `main`
- 在 migration 里 `DROP TABLE`（重置请用 `db/dev/reset.sql`）
- 对外接口使用 `SELECT *`
- 未经声明擅自新增第三方依赖（要加依赖 → 向 owner 提 PR）
- 把真实学号、姓名、身份证等个人信息写进仓库
- 把完整 AI 对话原文贴进 `docs/ai-log/`（只贴摘要 + 证据编号）

## 6 常用命令

```bash
# 本地主从环境
docker compose -f ops/docker/docker-compose.yml up -d

# 应用迁移（Flyway 由 Spring Boot 启动时自动执行，也可单独跑）
./mvnw -f apps/api/pom.xml flyway:migrate

# 编译与测试
./mvnw -f apps/api/pom.xml -q verify

# 前端
cd web && pnpm install && pnpm dev

# 契约 lint
npx --yes @redocly/cli lint docs/api/openapi.yaml
```

## 7 写代码前的自检（AI 与人都要过一遍）

- [ ] 我改动的目录是不是我负责的？跨域了吗？
- [ ] 有 SQL 落在 repository 之外吗？
- [ ] 新表/字段有没有 migration？能不能重复执行？
- [ ] 接口返回值是不是 DTO？ID 是不是字符串？
- [ ] 时间是不是 UTC？
- [ ] 查询有没有带 `@DataScope`？
- [ ] 契约与数据字典同步了吗？
- [ ] 提交信息带日志编号了吗？

## 8 各 AI 工具的配置入口（规则只有一份，其余都是入口）

为避免"四份规则互相打架"，本项目**只维护 `AGENTS.md` 一份规则**，其他工具的文件都指向它：

| 工具 | 读取的文件 | 说明 |
| --- | --- | --- |
| OpenAI Codex / Codex CLI | `AGENTS.md` | 原生读取 |
| Claude Code | `CLAUDE.md`（内含 `@AGENTS.md` 引用） | 通过引用加载，不复制内容 |
| Cursor | `.cursor/rules/00-project.mdc` | `alwaysApply: true` |
| GitHub Copilot | `.github/copilot-instructions.md` | 仓库级指令 |
| Cline / Roo Code | `.clinerules` | 项目根目录 |
| 其他工具（Aider / Windsurf / Zed…） | 手动指向 `AGENTS.md` | 不要另建规则文件 |

**修改规则时只改 `AGENTS.md`**；如果某个工具需要额外语法，只加"入口"，不复制条文。

## 9 启动提示词（复制给任何 AI 助手）

```
请按顺序阅读本仓库以下文件，读完用 5 行总结你的理解，这一轮不要写任何代码：
1) AGENTS.md（硬规则，优先级最高，冲突时以它为准）
2) docs/系统是怎么跑起来的.md（架构与数据边界）
3) docs/db/共享内核-v1.0.md（表口径、组织隔离、已冻结的裁决）
4) docs/api/conventions.md 与 docs/api/openapi.yaml（接口约定）
5) docs/adr/ 全部（历史决策，不要推翻已定方案）
6) 我负责的域相关文件（我会告诉你域名）

之后每次改动前，请先复述你将要遵守的 3 条约束，再动手。
```

> 完整阅读顺序说明见 `docs/阅读顺序.md`。

