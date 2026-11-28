# CLAUDE.md — Claude Code 入口

> 本项目规则以 **AGENTS.md** 为唯一来源，本文件只做入口与摘要，避免两处规则打架。

@AGENTS.md

## 开工前请按顺序读（读完再动手）

1. `AGENTS.md` —— 硬规则，冲突时以它为准
2. `docs/系统是怎么跑起来的.md` —— 架构与数据边界
3. `docs/db/共享内核-v1.0.md` —— 表口径、组织隔离、已冻结的十条裁决
4. `docs/api/conventions.md` + `docs/api/openapi.yaml` —— 接口约定
5. `docs/adr/` —— 历史决策，不要推翻已定方案

## 你可以直接复制的启动提示词

```
请按顺序阅读本仓库以下文件，读完用 5 行总结你的理解，这一轮不要写任何代码：
1) AGENTS.md（硬规则，优先级最高）
2) docs/系统是怎么跑起来的.md
3) docs/db/共享内核-v1.0.md
4) docs/api/conventions.md 与 docs/api/openapi.yaml
5) docs/adr/ 全部
6) 我负责的域相关文件（我会告诉你域名）
之后每次改动前，先复述你会遵守的 3 条约束，再动手。
```

## 三条最容易违反的（记住这个就够本了）

1. **SQL 只能出现在 repository 层**，且查询要带 `@DataScope`。
2. **禁止 ORM 自动建表**，一切 DDL 只进 `db/migrations`，且可重复执行。
3. **ID 在 JSON 里必须是字符串，时间必须是 UTC**。

## 不要做的事

- 不要改别人已合并的迁移；不要跨域 import 别人的 repository。
- 不要提交 `.env`、密钥、真实个人信息（仓库是公开的）。
- 不要为了"看起来更专业"引入新依赖或新框架，先提 PR 讨论。
