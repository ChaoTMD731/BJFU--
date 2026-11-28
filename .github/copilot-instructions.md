# GitHub Copilot 项目指令

本仓库的权威规则见根目录 **AGENTS.md**，以下是必须遵守的最小集。

## 生成代码时必须遵守

1. **分层**：`controller → service → repository`。禁止反向依赖，禁止跨域直接调用别人的 repository。
2. **SQL 只出现在 repository 层**（Mapper XML 或 `@Select` 注解）。service/controller 里出现 SQL 字符串即为违规。
3. **禁止 ORM 自动建表**（`ddl-auto=none`）。所有 DDL 只写进 `db/migrations/V0xx__*.sql`，且必须可重复执行。
4. **ID 一律字符串化**（`@JsonSerialize(using = ToStringSerializer.class)`）；**时间一律 UTC**，接口传 ISO-8601 带 `Z`。
5. **枚举用大写英文常量**（`FOREST`/`SENSOR`/`PRIMARY`），禁止魔法数字与中文字面量入参。
6. **查询必须带 `@DataScope`**（白名单：字典表、`sys_*`、`platform_*`）。
7. **Entity 不得直接作为接口返回值**，必须转 DTO。

## 不要生成

- `ddl-auto=update` / `hibernate.hbm2ddl.auto`
- 在 service 里拼 SQL 字符串
- 修改已合并的迁移文件
- 硬编码的 IP、密码、密钥
- `SELECT *` 用于对外接口

## 参考

- 表口径：`docs/db/共享内核-v1.0.md`
- 接口约定：`docs/api/conventions.md`
- 决策记录：`docs/adr/`
