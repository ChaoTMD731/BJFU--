# ADR-0001 技术栈选型

- **状态**：已采纳（2026-11-28）
- **决策人**：全组
- **相关**：`docs/db/共享内核-v1.0.md`、`AGENTS.md`

## 背景

任务书《系统的数据库持久层设计工作》要求"选择开发语言与持久层框架，完成实体类与表的映射"，
**未指定具体语言**；但报告模板 §6.1 的示例写的是 `Java 17 + MyBatis 3.5 / Python 3.12 + SQLAlchemy`，
§6.5 的示例代码是 MyBatis-Plus 注解（`@TableName`、`@TableId(type = IdType.ASSIGN_ID)`）。

## 选项

| 选项 | 优点 | 缺点 |
| --- | --- | --- |
| A. Java 17 + Spring Boot 3.2 + MyBatis-Plus | 与模板示例一致，零解释成本；Actuator 自带健康检查/指标；SQL 手写可见 | 代码量大，需引入 Maven |
| B. Python 3.12 + FastAPI + SQLAlchemy 2 + Alembic | 出活快、OpenAPI 天然 | 与模板示例不一致，答辩需多解释 |
| C. Node + NestJS + Prisma | 前后端同语言 | Prisma 弱化 SQL/DDL 展示，与课设评分点冲突 |

## 决策

选 **A**：Java 17 + Spring Boot 3.2 + MyBatis-Plus 3.5 + Flyway；MySQL 8.0.36；
前端 React 18 + Vite + TypeScript + Ant Design；客户端 Electron。

## 后果

- ✅ 与报告模板示例一致，评分解释成本最低；Actuator 让"可观测"几乎免费。
- ⚠️ 需安装 Maven；DDL 必须手写进 `db/migrations`（禁用 ORM 自动建表）。
- ⚠️ 团队需统一 JDK 17 与 MySQL 8.0.36 版本，版本差异会引发排序规则/语法问题。
