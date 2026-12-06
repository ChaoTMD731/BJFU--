param(
  [Parameter(Mandatory = $true)][string]$Repo,
  [int]$Port = 3307,
  [switch]$SeedOnly
)

# 用 mysql 客户端 + 输入重定向灌 SQL。
# 不能用 PowerShell 管道（$sql | mysql）：PS 5.1 会按 $OutputEncoding（默认 GBK/ASCII）转码，
# 中文会变成 '?'。这是本项目踩过的真实坑（2026-12-03 演示库 org/region/device 名称被写坏）。

$ErrorActionPreference = 'Continue'
if (Get-Variable -Name PSNativeCommandUseErrorActionPreference -ErrorAction SilentlyContinue) { $PSNativeCommandUseErrorActionPreference = $false }

$bin = 'C:\Program Files\MySQL\MySQL Server 8.0\bin'
$m = "$bin\mysql.exe"
$argsCommon = "--host=127.0.0.1 -P$Port -uroot --default-character-set=utf8mb4 lincao"

function Apply-SqlFile([string]$path) {
  if (-not (Test-Path -LiteralPath $path)) { Write-Host "SKIP missing: $path"; return $true }
  $cmd = "`"$m`" $argsCommon < `"$path`""
  $out = cmd /c $cmd 2>&1
  if ($LASTEXITCODE -ne 0) {
    Write-Host "FAIL: $(Split-Path $path -Leaf)"
    $out | Select-Object -First 5 | ForEach-Object { Write-Host "   $_" }
    return $false
  }
  Write-Host "OK  : $(Split-Path $path -Leaf)"
  return $true
}

if (-not $SeedOnly) {
  Write-Host '[1/4] 重建库 lincao ...'
  & $m "--host=127.0.0.1" "-P$Port" '-uroot' -e "DROP DATABASE IF EXISTS lincao; CREATE DATABASE lincao DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;" 2>&1 | Out-Null
}

Write-Host '[2/4] 按序应用迁移 ...'
$ok = $true
foreach ($f in (Get-ChildItem (Join-Path $Repo 'db\migrations\*.sql') | Sort-Object Name)) {
  if (-not (Apply-SqlFile $f.FullName)) { $ok = $false }
}

Write-Host '[3/4] 应用种子 ...'
foreach ($f in (Get-ChildItem (Join-Path $Repo 'db\seed\*.sql') | Sort-Object Name)) {
  if (-not (Apply-SqlFile $f.FullName)) { $ok = $false }
}

Write-Host '[4/4] 应用测试数据（各域） ...'
$testdata = @(
  'db\testdata\res\01_res_seed.sql',
  'db\testdata\warn\01_warn_testdata.sql',
  'db\testdata\ops\01_ops_testdata.sql',
  'db\testdata\rpt\01_rpt_testdata.sql'
)
foreach ($rel in $testdata) {
  if (-not (Apply-SqlFile (Join-Path $Repo $rel))) { $ok = $false }
}

Write-Host ''
Write-Host '=== 结果 ==='
& $m "--host=127.0.0.1" "-P$Port" '-uroot' '-t' '--default-character-set=utf8mb4' 'lincao' -e "SELECT (SELECT COUNT(*) FROM core_org) orgs, (SELECT COUNT(*) FROM core_region) regions, (SELECT COUNT(*) FROM core_device) devices, (SELECT COUNT(*) FROM core_sensor) sensors, (SELECT COUNT(*) FROM env_monitor_data) env_rows, (SELECT COUNT(*) FROM warn_record) warns, (SELECT COUNT(*) FROM res_resource) res, (SELECT COUNT(*) FROM ops_device_status) ops, (SELECT COUNT(*) FROM rpt_report) rpt;"
Write-Host '=== 中文抽查（应为中文，不是问号）==='
& $m "--host=127.0.0.1" "-P$Port" '-uroot' '-t' '--default-character-set=utf8mb4' 'lincao' -e "SELECT org_name FROM core_org WHERE org_id=1; SELECT region_name FROM core_region ORDER BY region_id LIMIT 2; SELECT device_name FROM core_device WHERE device_id=301;"

if (-not $ok) { Write-Host 'RESULT: 有文件执行失败'; exit 1 }
Write-Host 'RESULT: OK'
