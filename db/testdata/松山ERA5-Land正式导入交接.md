# 松山 ERA5-Land 正式导入交接

请在**团队数据库部署机**上执行。目标是 `127.0.0.1:3307` 上的 `lincao` 主库，目标库须先应用 V010。导入时使用原始 CDS Kelvin CSV。时间从 2022-01-01 00:00 UTC 到 2024-12-31 23:00 UTC，共 26,304 小时。 [项目运行手册](../../docs/runbook.md)

## 所需文件

以下文件已在 `main`。在同步后的仓库根目录执行即可。

| 文件 | 用途 |
| --- | --- |
| [V010 迁移](../migrations/V010__env.sql) | 提供正式目标表 `env_monitor_data` |
| [正式导入脚本](import_era5_songshan.py) | 校验并写入温度、相对湿度，来源标为 `REANALYSIS` |
| [CDS 全量原始 CSV](../../docs/分工/数据调研/成员1/era5_songshan_2022_2024.csv) | 标准输入，气温及露点保持 K 单位 |
| [字段映射与处理说明](松山ERA5-Land字段映射与处理说明.md) | 字段、单位、相对湿度推导与来源说明 |

执行前准备 Python 3.10 或更新版本、MySQL 客户端、部署机现有的 MySQL 客户端选项文件，以及团队为本批回填分配的雪花节点号。

## 在部署机执行

下面的 PowerShell 会检查原始文件哈希、目标端口、主库只读状态及目标表，然后先跑全量预检、再正式导入两遍。每次正式执行的 JSON 单独保存。

```powershell
$ErrorActionPreference = 'Stop'
$csv = 'docs/分工/数据调研/成员1/era5_songshan_2022_2024.csv'
$script = 'db/testdata/import_era5_songshan.py'
$knownHash = '6d1c74e066962aecdf38d6ff2db726cb681879db6be6fc4f8d571801b87022fa'
if ((Get-FileHash -LiteralPath $csv -Algorithm SHA256).Hash -ne $knownHash) {
    throw 'CSV SHA-256 不匹配。请用 GitHub 原始下载的文件重新核对。'
}

$mysqlCommand = Get-Command mysql.exe -ErrorAction SilentlyContinue
$mysql = if ($mysqlCommand) {
    $mysqlCommand.Source
} else {
    'C:/Program Files/MySQL/MySQL Server 8.0/bin/mysql.exe'
}
if (-not (Test-Path -LiteralPath $mysql -PathType Leaf)) {
    throw '找不到 mysql.exe，请确认部署机上的客户端路径。'
}
$configPrompt = Read-Host '输入现有 MySQL 客户端选项文件的路径'
$clientConfig = (Resolve-Path -LiteralPath $configPrompt).Path
$nodeText = Read-Host '输入团队分配给本批回填的雪花节点号（0–1023）'
$node = 0
if (-not [int]::TryParse($nodeText, [ref]$node) -or $node -lt 0 -or $node -gt 1023) {
    throw '雪花节点号必须是 0–1023 的整数。'
}

$preflightSql = @'
SELECT @@port, @@GLOBAL.read_only, @@GLOBAL.super_read_only,
       COUNT(*) FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name = 'env_monitor_data'
  AND table_type = 'BASE TABLE';
'@
$probe = & $mysql "--defaults-extra-file=$clientConfig" --protocol=TCP --host=127.0.0.1 --port=3307 --database=lincao --batch --skip-column-names "--execute=$preflightSql"
if ($LASTEXITCODE -ne 0 -or ($probe -join ' ') -notmatch '^3307s+0s+0s+1$') {
    throw '主库预检失败。请确认 3307 可写且已应用 V010。'
}

$dryOutput = & python $script $csv --source-type REANALYSIS
if ($LASTEXITCODE -ne 0) { throw '全量 CSV 预检失败。' }
$dryRun = ($dryOutput -join [Environment]::NewLine) | ConvertFrom-Json
if ($dryRun.hours -ne 26304 -or $dryRun.expected -ne 52608 -or $dryRun.humidity_clipped -ne 0) {
    throw '全量预检与归档校验结果不一致。'
}

$runDir = Join-Path 'data/processed' ('songshan-formal-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $runDir | Out-Null
$importArgs = @(
    $script, $csv,
    '--source-type', 'REANALYSIS',
    '--apply', '--mysql', $mysql, '--defaults-extra-file', $clientConfig,
    '--host', '127.0.0.1', '--port', '3307', '--database', 'lincao',
    '--snowflake-node', "$node"
)

foreach ($name in '01-first-run.json', '02-rerun.json') {
    $output = & python @importArgs
    if ($LASTEXITCODE -ne 0) { throw "导入失败，请检查终端错误：$name" }
    $output | Set-Content -LiteralPath (Join-Path $runDir $name) -Encoding UTF8
    $result = ($output -join [Environment]::NewLine) | ConvertFrom-Json
    if ($result.expected -ne 52608 -or $result.actual -ne 52608 -or $result.humidity_clipped -ne 0) {
        throw "验收数值不一致，请保留 JSON：$name"
    }
    if ($name -eq '02-rerun.json' -and $result.inserted -ne 0) {
        throw "重跑出现新增记录，请保留 JSON：$name"
    }
}
Get-ChildItem -LiteralPath $runDir -File | Select-Object -ExpandProperty FullName
```

如果脚本因已有记录冲突而中止，保留终端错误并交回成员 2 核对。若首跑前目标窗口为空，首跑预期新增 **52,608** 条。如果部分记录已存在且完全一致，首跑新增会相应减少。

## 回传验收

请上传上述目录里的 `01-first-run.json` 和 `02-rerun.json`。两份结果的 `expected` 和 `actual` 都应为 **52,608**，`humidity_clipped` 都应为 **0**，第二份的 `inserted` 应为 **0**。首跑新增条数以正式日志为准。
