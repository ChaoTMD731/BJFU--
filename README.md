# 智慧林草系统 · 数据库课程设计

> 北京林业大学 2026—2027 学年第 1 学期《数据库原理及应用》课程设计
> 设计案例：**智慧林草系统**（2026 年 AI 融合版任务书）· 信息学院 · 命题人：崔晓晖

## 一句话定位

用 MySQL 8.0 建成一套**有约束、有视图、有存储过程与触发器、可备份可恢复、可现场演示**的林草管理数据库；
配套分层 API 与可下载的瘦客户端（Electron）。

## 系统架构

```
┌─ 客户端（Electron，可下载）──────────┐      ┌─ 服务器（本机 8080）─────────────┐
│  Renderer: React + Vite + TS        │      │  Spring Boot（模块化单体）        │
│    ↑ contextBridge 白名单            │ HTTP │   controller → service → repo     │
│  Main 进程 = BFF（鉴权/多地址/探活）  │ ───▶ │        └─ MyBatis-Plus（手写 SQL）│
└─────────────────────────────────────┘      │  MySQL 8.0.36  3307 主 / 3308 从  │
                                             └──────────────────────────────────┘
```

## 技术栈

| 层 | 选型 | 说明 |
| --- | --- | --- |
| 数据库 | MySQL 8.0.36（utf8mb4 / InnoDB） | 任务书推荐；窗口函数、存储过程、触发器、复制均可演示 |
| 后端 | Java 17 + Spring Boot 3.2 + MyBatis-Plus 3.5 | 与报告模板示例（`@TableName` / `IdType.ASSIGN_ID`）一致 |
| 迁移 | Flyway（`db/migrations`） + 手写 DDL | 禁止 ORM 自动建表；脚本可重复执行 |
| 契约 | springdoc → `docs/api/openapi.yaml` | 前后端并行，CI 校验 |
| 前端 | React 18 + Vite + TypeScript + Ant Design | |
| 客户端 | Electron（主进程作 BFF） | 规避 CORS，token 不进 renderer |
| CI | GitHub Actions | 空库迁移 + 约束验证 + 编译 + 契约 lint |

## 目录结构

```
.
├─ README.md                  本文件：架构 / 启动 / 分工 / 索引
├─ AGENTS.md                  ★ AI 编码规则（Claude / Codex 必读）
├─ docs/
│  ├─ 规范/                   团队 AI 使用提示规范、AI 日志模板
│  ├─ adr/                    架构决策记录（一条决策一个文件）
│  ├─ db/共享内核-v1.0.md       ★ 冻结版：表口径 + 裁决记录 + 签字位
│  ├─ db/时态数据设计约定.md    半开区间、as-of 模板、快照论证
│  ├─ api/openapi.yaml        契约入口（$ref 引用各域）
│  ├─ api/paths/<域>.yaml      各域自维护的路径定义
│  ├─ api/conventions.md      分页 / 时间 / ID / 错误码
│  ├─ ai-log/<成员>.md         AI 日志（每人一个文件，避免冲突）
│  ├─ 分工/分工表.md           成员 × 业务线 × 交付物 × 日志号段
│  └─ runbook.md              启动 / 备份 / 恢复 / 排障
├─ db/
│  ├─ migrations/             V0xx__*.sql（号段分配见 docs/db/共享内核-v1.0.md）
│  ├─ seed/                   V090__seed.sql（仅组长可改）
│  └─ dev/reset.sql           开发期重置脚本（DROP 后可重建）
├─ apps/api/                  Spring Boot 服务端
├─ apps/desktop/              Electron 壳
├─ web/                       前端源码
├─ ops/
│  ├─ docker/docker-compose.yml   本地主从环境
│  └─ windows/                     WinSW 服务、看门狗、启动脚本
└─ .github/                   CODEOWNERS / PR 模板 / CI
```

## 快速开始（D0 骨架完成后可用）

```bash
# 1) 起本地 MySQL 主从（3307 主 / 3308 从）
docker compose -f ops/docker/docker-compose.yml up -d

# 2) 起 API（Spring Boot 启动时 Flyway 自动执行 db/migrations）
./mvnw -f apps/api/pom.xml spring-boot:run

# 3) 起前端（开发态）
cd web && pnpm install && pnpm dev

# 4) 健康检查
curl http://127.0.0.1:8080/actuator/health
```

## 分工（草案，待全组签字）

| 成员 | 主责业务线 | 横切专题 | 迁移号段 | AI 日志号段 |
| --- | --- | --- | --- | --- |
| 成员1（组长） | 统计分析 | 平台域 `core_*`、组织隔离、RBAC、审计 | `V001–V009`、`V050–V059`、`V090` | L-01～L-19 |
| 成员2 | 环境监测 | 分区与归档、明细↔汇总口径、客户端壳 | `V010–V019` | L-20～L-39 |
| 成员3 | 灾害预警（含公众反馈） | 触发器、安全审查 | `V020–V029` | L-40～L-59 |
| 成员4 | 资源管理 + 设备管理 | 索引与 SQL 优化、主从/备份/看门狗 | `V030–V049` | L-60～L-79 |

## 文档索引

| 想知道 | 看 |
| --- | --- |
| **先读什么**（新人/新 AI 上手指南） | `docs/阅读顺序.md` |
| **环境怎么配、clone / push 怎么走** | `docs/入职/克隆与推送.md` |
| **这个系统到底怎么跑起来**（给新人/老师看，不需要数据库基础） | `docs/系统是怎么跑起来的.md` |
| 怎么用 AI、怎么核验、怎么写日志 | `docs/规范/` |
| 表结构为什么这样设计 | `docs/db/共享内核-v1.0.md` + `docs/adr/` |
| 接口怎么调、错误码是什么 | `docs/api/conventions.md` + `openapi.yaml` |
| 服务怎么起、数据怎么恢复 | `docs/runbook.md` |
| 谁负责什么 | `docs/分工/分工表.md` |
| **数据从哪来、谁去调研、怎么验收** | `docs/分工/数据调研任务书.md` |
| **环境监测表字段契约（已冻结）** | `docs/db/环境监测数据契约.md` |
| **数据来源与待确认清单** | `docs/db/数据来源说明.md` |

## 分支与提交规范（摘要）

- `main` 受保护，只接受 PR，必须 1 人评审；禁止直推与 force push
- 分支：`feat/<域>-<事项>`、`fix/<域>-<问题>`、`docs/<事由>`、`spike/<问题>`；**寿命 ≤ 2 天**
- 提交：`<类型>(<域>): <动作> [AI日志编号]`，例 `feat(env): 监测数据表与约束 [L-ENV-03]`
- 号段：迁移与 AI 日志按人分配，**不许改别人的编号**

## 三条铁律

1. **SQL 只在 repository 层**，且必须经 `@DataScope` 注入组织范围
2. **DDL 只经 `db/migrations`**，禁止手工改库、禁止 ORM 自动建表
3. **契约先行**：新增表/字段/接口，必须同步 数据字典 + migration + `openapi.yaml` 三件套
