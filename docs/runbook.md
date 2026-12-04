# 运行手册（Runbook）

> 面向"服务器那台机器"的日常操作：启动、停止、备份、恢复、排障、演示。
> 默认环境：Windows 11 + 原生 MySQL 8.0.36（3307 主 / 3308 从）+ Spring Boot 8080。

## 1 端口与目录

| 端口 | 用途 | 可见范围 |
| --- | --- | --- |
| 3306 | 课程实验用 MySQL（**项目不使用，勿动**） | 本机 |
| 3307 | 项目主库 | **仅 127.0.0.1** |
| 3308 | 项目从库 | **仅 127.0.0.1** |
| 8080 | 业务 API | 局域网（防火墙限内网段） |
| 9090 | 健康检查/指标 | 本机 |
| 5173 / 8088 | 前端 dev / Adminer | 本机 |

```
D:\lincao\
├─ app\        lincao.jar + application-prod.yml
├─ mysql-master\   datadir + my.ini
├─ mysql-replica\  datadir + my.ini
├─ backups\    每日增量 / 每周全量
└─ logs\       应用日志、慢查询日志、看门狗日志
```

## 2 启动（按序）

```powershell
# 1) 主库
Start-Service MySQL80-LinCao-Master     # 或 mysqld --defaults-file=D:\lincao\mysql-master\my.ini
# 2) 从库
Start-Service MySQL80-LinCao-Replica
# 3) 校验复制状态（Seconds_Behind_Source 应为 0）
mysql -h127.0.0.1 -P3308 -uroot -p -e "SHOW REPLICA STATUS\G" | Select-String "Running|Behind"
# 4) 应用
Start-Service LinCaoApi                 # WinSW 包装的 Windows 服务
# 5) 健康检查
curl http://127.0.0.1:8080/actuator/health
```

可选：`ops/windows/start-all.ps1` 一次完成，并打印本机可填的客户端地址。

## 3 防火墙（只放行内网段）

```powershell
New-NetFirewallRule -DisplayName "LinCao API 8080" -Direction Inbound `
  -Protocol TCP -LocalPort 8080 -RemoteAddress 172.27.128.0/21 `
  -Action Allow -Profile Public,Private
```
**注意**：3307/3308 不建任何入站规则，数据库永不出本机。

## 4 备份

```powershell
# 每日增量（binlog 连续归档 + 每日全量 mysqldump）
mysqldump -h127.0.0.1 -P3307 -uroot -p --single-transaction --set-gtid-purged=ON `
  --databases lincao > D:\lincao\backups\daily\lincao_$(Get-Date -f yyyyMMdd_HHmm).sql
# 每周全量（含例程与触发器）
mysqldump ... --routines --triggers --events --single-transaction > weekly\...
```
- 保留：每日 14 天、每周 8 周、月末 6 个月
- **异地副本**：每周拷贝到 U 盘/网盘（任务书要求"异地或离线副本"）
- binlog 保留：`binlog_expire_logs_seconds = 604800`（7 天）

## 5 恢复到指定时刻（PITR）

```powershell
# 1) 停应用，防止写入
Stop-Service LinCaoApi
# 2) 恢复最近一次全量
mysql -h127.0.0.1 -P3307 -uroot -p < D:\lincao\backups\weekly\xxx.sql
# 3) 重放 binlog 到故障前一刻
mysqlbinlog --start-datetime="2026-12-01 08:00:00" --stop-datetime="2026-12-01 09:30:00" `
  D:\lincao\mysql-master\binlog\mysql-bin.0000xx | mysql -h127.0.0.1 -P3307 -uroot -p
# 4) 校验：逐表记录数与业务核对
# 5) 启应用
```
**验收标准**：恢复后逐表记录数与业务核对一致，保留截图。

## 6 看门狗

`ops/windows/watchdog.ps1`：每 30 秒请求 `/actuator/health`，连续 3 次失败则重启 `LinCaoApi` 服务，并写 `logs\watchdog.log`。
注册：计划任务（开机启动、最高权限、无用户登录也运行）。

## 7 排障清单

| 现象 | 先查 | 常见原因 |
| --- | --- | --- |
| 客户端白屏 | `curl /actuator/health` | 服务未起 / 地址填错 / 防火墙 |
| 健康检查 DOWN | `db` 字段、mysqld 是否在跑 | 主库未启动 / 端口冲突 |
| 写入报 1452 | 外键约束名 | 引用了不存在的主表行（先查种子） |
| 写入报 1062 | 唯一索引名 | 重复在任部署 / 重复主责 / 业务编号重复 |
| 从库延迟 | `SHOW REPLICA STATUS` | 大事务 / 网络 / 单线程回放 |
| 客户端连接 403 | 角色 + 组织范围 | 数据权限并集未生效 |
| 时间差 8 小时 | JVM 时区 | 加 `-Duser.timezone=UTC` |

## 8 答辩演示脚本（5 分钟）

1. 启动：`start-all.ps1` → 打印两个地址 → 打开客户端
2. 登录管理账号 → 展示组织树与区域列表（数据权限）
3. 登录护林员账号 → 同一列表只剩自己区域（**行级过滤对比**）
4. 插入一条脏数据 → 被约束拒绝（截图/终端可见）
5. 展示 as-of 查询：设备换区前后归属（**时态模型**）
6. EXPLAIN 对比：有索引/无索引
7. 删库 → 从备份恢复到指定时刻 → 记录数核对一致（**可恢复性**）
8. 关掉 API → 看门狗自动拉起（**自愈**）

## 9 数据库账号与最小权限

| 账号 | 用途 | 权限 | 现状 |
| --- | --- | --- | --- |
| `root`@`127.0.0.1` | 只做迁移与运维 | 全部 | ⚠️ **空口令**，仅本机可用；封版前必须处理（见 §9.3） |
| `lincao_app`@`127.0.0.1` | API 运行时专用 | `SELECT/INSERT/UPDATE/DELETE ON lincao.*` | ✅ 已建立，API 已切换 |

### 9.1 建立与授权（已执行，留存备查）

```sql
CREATE USER IF NOT EXISTS 'lincao_app'@'127.0.0.1' IDENTIFIED BY '<强口令>';
GRANT SELECT, INSERT, UPDATE, DELETE ON lincao.* TO 'lincao_app'@'127.0.0.1';
FLUSH PRIVILEGES;
```

**刻意不给**：`CREATE/DROP/ALTER`（DDL 只走 migration，由 root 执行）、`mysql.*` 读取权限。

### 9.2 验证最小权限（两步都要做）

```powershell
mysql --host=127.0.0.1 -P3307 -ulincao_app -p lincao -e "SELECT COUNT(*) FROM env_monitor_data;"   # 应成功
mysql --host=127.0.0.1 -P3307 -ulincao_app -p lincao -e "CREATE TABLE t(i INT);"                    # 应报 1142
mysql --host=127.0.0.1 -P3307 -ulincao_app -p lincao -e "SELECT COUNT(*) FROM mysql.user;"          # 应报 1142
```

### 9.3 API 如何取口令

`apps/api/src/main/resources/application.yml` 里是占位默认值，正式运行用环境变量覆盖：

```powershell
$env:LINCAO_DB_USER = 'lincao_app'
$env:LINCAO_DB_PASSWORD = '<强口令>'
java -Duser.timezone=UTC -jar apps/api/target/lincao-api-0.1.0.jar
```

> 仓库里的默认口令**仅用于本机开发库**；对外部署必须用环境变量，且不得写入 Git。

### 9.4 root 收紧清单（封版前完成）

- [ ] `ALTER USER 'root'@'127.0.0.1' IDENTIFIED BY '<强口令>';`
- [ ] 确认没有 `root'@'%'`：`SELECT user, host FROM mysql.user;`
- [ ] 把新口令写入部署机的口令保管处（不要进 Git）
- [ ] 迁移脚本改用 `--defaults-extra-file`，不再明文传口令
- [ ] 复核：`mysql -ulincao_app` 仍可读写、`root` 空口令登录失败

## 10 报表归档目录与启动工作目录

报表下载接口从 `lincao.reports.directory`（默认 `data/reports`）读归档 CSV。
该值是**相对路径**，解析基准是进程工作目录，因此启动 API 时工作目录必须是仓库根：

```powershell
# 正确：工作目录 = 仓库根
Start-Process java -ArgumentList '-Duser.timezone=UTC','-jar','apps\api\target\lincao-api-0.1.0.jar' `
  -WorkingDirectory 'D:\...\大课设项目'

# 也支持显式指定（可用环境变量覆盖）
$env:LINCAO_REPORTS_DIR = 'D:\...\大课设项目\data\reports'
```

否则接口会返回 `409 RPT_0411 归档文件不可用`（文件其实在，只是没找到）。
