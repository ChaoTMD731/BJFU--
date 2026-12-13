param(
  [Parameter(Mandatory = $true)][string]$Repo,
  [string]$Datadir = 'D:\lincao\mysql-master',
  [int]$Port = 3307,
  [string]$BindAddress = $(if ($env:LINCAO_DB_BIND) { $env:LINCAO_DB_BIND } else { '127.0.0.1' })
)

$ErrorActionPreference = 'Continue'
if (Get-Variable -Name PSNativeCommandUseErrorActionPreference -ErrorAction SilentlyContinue) { $PSNativeCommandUseErrorActionPreference = $false }

$bin  = 'C:\Program Files\MySQL\MySQL Server 8.0\bin'
$base = 'C:\Program Files\MySQL\MySQL Server 8.0'

if (-not (Test-Path $Datadir)) { New-Item -ItemType Directory -Path $Datadir -Force | Out-Null }
if (-not (Test-Path (Join-Path $Datadir 'ibdata1'))) {
  Write-Host '[init] initializing datadir ...'
  & "$bin\mysqld.exe" --initialize-insecure --basedir="$base" --datadir="$Datadir" --console 2>&1 | Out-Null
  if (-not (Test-Path (Join-Path $Datadir 'ibdata1'))) { Write-Host 'ERROR: init failed'; exit 1 }
  Write-Host '[init] done'
} else {
  Write-Host '[init] datadir exists, skip'
}

$listening = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
if (-not $listening) {
  Write-Host "[start] starting mysqld on $Port ..."
  $p = Start-Process -FilePath "$bin\mysqld.exe" `
    -ArgumentList "--basedir=`"$base`"", "--datadir=`"$Datadir`"", "--port=$Port", `
                  "--bind-address=$BindAddress", "--mysqlx=0", "--console" `
    -PassThru -WindowStyle Hidden
  $ok = $false
  for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep -Milliseconds 1000
    if (Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue) { $ok = $true; break }
  }
  if (-not $ok) { Write-Host 'ERROR: mysqld not listening'; exit 1 }
  Write-Host "[start] up, pid=$($p.Id)"
} else {
  Write-Host "[start] already listening on $Port"
}

$m = "$bin\mysql.exe"
$margs = @('-h127.0.0.1', "-P$Port", '-uroot', '--skip-password', '--default-character-set=utf8mb4')
& $m @margs -e "CREATE DATABASE IF NOT EXISTS lincao DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;" 2>&1 | Out-Null

Write-Host '[schema] applying migrations + seed (idempotent) ...'
foreach ($f in @('V001__core.sql','V010__env.sql')) {
  $p = Join-Path $Repo "db\migrations\$f"
  if (Test-Path $p) {
    $sql = $null
    $null = cmd /c "`"$m`" @margs lincao < `"$p`"" 2>&1
    if ($LASTEXITCODE -ne 0) { Write-Host "FAIL: $f" } else { Write-Host "OK  : $f" }
  }
}
$seed = Join-Path $Repo 'db\seed\V090__seed.sql'
if (Test-Path $seed) {
  $sql = Get-Content -LiteralPath $seed -Raw -Encoding UTF8
  $null = cmd /c "`"$m`" @margs lincao < `"$p`"" 2>&1
  if ($LASTEXITCODE -ne 0) { Write-Host 'FAIL: V090' } else { Write-Host 'OK  : V090__seed.sql' }
}

Write-Host '[status] objects:'
& $m @margs -t -e "SELECT table_type, COUNT(*) AS cnt FROM information_schema.tables WHERE table_schema='lincao' GROUP BY table_type;"
Write-Host '[status] key rows:'
& $m @margs -t lincao -e "SELECT (SELECT COUNT(*) FROM core_region) AS regions, (SELECT COUNT(*) FROM core_sensor) AS sensors, (SELECT COUNT(*) FROM env_monitor_data) AS monitor_rows;"
Write-Host "[done] 3307 ready (bind=$BindAddress). connection: mysql -h127.0.0.1 -P$Port -uroot lincao"
