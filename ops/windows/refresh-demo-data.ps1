param(
  [int]$Port = 3307,
  [string]$Db = 'lincao',
  [int]$BackfillDays = 3
)

# 把演示数据"补到当前小时"：
#   1) 环境模拟数据（202/203/204 的 406–411 测点）逐小时补齐
#   2) 设备状态（301–306）逐小时补齐；306 最近 3 小时置为 OFFLINE（保证离线演示有料）
#   3) 通知回执：补 sent_at；已结案预警的每条通知置 ACKED 并给 ack_at
# 幂等：全部按唯一键 ON DUPLICATE KEY UPDATE 空操作；重复执行结果一致。
# 注意：本机 MySQL 在 3307；SQL 通过 UTF-8 文件 + 输入重定向执行，避免 PowerShell 管道转码。

$ErrorActionPreference = 'Stop'
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
if (-not (Test-Path $mysql)) { throw "找不到 mysql 客户端：$mysql" }

$nowUtc = [DateTime]::UtcNow
$hourNow = $nowUtc.Date.AddHours($nowUtc.Hour)

function Cmd-Scalar([string]$sql) {
  $tmp = Join-Path $env:TEMP ('lincao_q_' + [guid]::NewGuid().ToString('N') + '.sql')
  [System.IO.File]::WriteAllText($tmp, $sql + "`n", (New-Object System.Text.UTF8Encoding($false)))
  $cmd = "`"$mysql`" -N --host=127.0.0.1 -P$Port -uroot --default-character-set=utf8mb4 $Db < `"$tmp`""
  $out = cmd /c $cmd 2>&1
  Remove-Item $tmp -Force -ErrorAction SilentlyContinue
  if ($LASTEXITCODE -ne 0) { throw "SQL 失败: $($out -join ' ')" }
  return (($out | Where-Object { $_ -ne $null -and "$_" -ne "" }) | Select-Object -Last 1)
}

function Run-SqlFile([string]$path) {
  $cmd = "`"$mysql`" --host=127.0.0.1 -P$Port -uroot --default-character-set=utf8mb4 $Db < `"$path`""
  $out = cmd /c $cmd 2>&1
  if ($LASTEXITCODE -ne 0) { throw "SQL 文件执行失败: $($out -join ' ')" }
  return $out
}

$sb = [System.Text.StringBuilder]::new()
[void]$sb.AppendLine('SET NAMES utf8mb4;')
[void]$sb.AppendLine('SET @now := UTC_TIMESTAMP();')

# ---------------- 1) 环境监测：模拟数据补齐 ----------------
$sensors = @(
  @{ id = 406; region = 202; metric = 'TEMP';     base = 1.5;  amp = 7.5;  phase = 9 },
  @{ id = 407; region = 202; metric = 'HUMIDITY'; base = 58.0; amp = 18.0; phase = 15 },
  @{ id = 408; region = 203; metric = 'TEMP';     base = -0.5; amp = 8.0;  phase = 9 },
  @{ id = 409; region = 203; metric = 'HUMIDITY'; base = 62.0; amp = 16.0; phase = 15 },
  @{ id = 410; region = 204; metric = 'TEMP';     base = 2.0;  amp = 7.0;  phase = 9 },
  @{ id = 411; region = 204; metric = 'HUMIDITY'; base = 55.0; amp = 17.0; phase = 15 }
)

[void]$sb.AppendLine('-- 1) 环境模拟数据补齐')
foreach ($s in $sensors) {
  $last = Cmd-Scalar ("SELECT IFNULL(DATE_FORMAT(MAX(collect_at), '%Y-%m-%d %H:%i:%s'), '') FROM env_monitor_data WHERE sensor_id = $($s.id) AND source_type = 'SIMULATED';")
  $lastText = ($last -join '').Trim()
  if ($lastText) { $start = [DateTime]::ParseExact($lastText, 'yyyy-MM-dd HH:mm:ss', $null).AddHours(1) }
  else { $start = $hourNow.AddDays(-$BackfillDays) }
  $maxRows = 24 * ($BackfillDays + 2)
  $count = 0
  $t = $start
  while ($t -lt $hourNow -and $count -lt $maxRows) {
    $hours = ($t - [DateTime]::new(2000, 1, 1, 0, 0, 0, [DateTimeKind]::Utc)).TotalHours
    $value = $s.base + $s.amp * [Math]::Sin(2 * [Math]::PI * (($hours + $s.phase) % 24) / 24)
    $value = [Math]::Round($value, 2)
    $stamp = $t.ToString('yyyy-MM-dd HH:mm:ss')
    $dataId = 8800000000000000000L + [long]$s.id * 1000000L + [long](((($t - [DateTime]::new(2000, 1, 1, 0, 0, 0, [DateTimeKind]::Utc)).TotalHours) -as [long]))
    [void]$sb.AppendLine("INSERT INTO env_monitor_data (data_id, sensor_id, region_id, collect_at, metric_value, data_status, source_type, created_at) VALUES ($dataId, $($s.id), $($s.region), '$stamp', $value, 'VALID', 'SIMULATED', UTC_TIMESTAMP()) ON DUPLICATE KEY UPDATE env_monitor_data.data_id = env_monitor_data.data_id;")
    $t = $t.AddHours(1)
    $count++
  }
  Write-Host ("  环境 sensor {0}: 补 {1} 行（{2} → {3}）" -f $s.id, $count, $start.ToString('MM-dd HH:mm'), $t.AddHours(-1).ToString('MM-dd HH:mm'))
}

# ---------------- 2) 设备状态补齐 ----------------
[void]$sb.AppendLine('-- 2) 设备状态补齐')
$deviceSource = @{ 301 = 'DEVICE_REPORT'; 302 = 'DEVICE_REPORT'; 303 = 'DEVICE_REPORT'; 304 = 'DEVICE_REPORT'; 305 = 'SYSTEM_INFER'; 306 = 'SYSTEM_INFER' }
$deviceRegion = @{ 301 = 201; 302 = 201; 303 = 203; 304 = 203; 305 = 201; 306 = 201 }
foreach ($dev in 301..306) {
  $last = Cmd-Scalar ("SELECT IFNULL(DATE_FORMAT(MAX(collect_at), '%Y-%m-%d %H:%i:%s'), '') FROM ops_device_status WHERE device_id = $dev;")
  $lastText = ($last -join '').Trim()
  if ($lastText) { $start = [DateTime]::ParseExact($lastText, 'yyyy-MM-dd HH:mm:ss', $null).AddHours(1) }
  else { $start = $hourNow.AddDays(-$BackfillDays) }
  $maxRows = 24 * ($BackfillDays + 2)
  $count = 0
  $t = $start
  while ($t -lt $hourNow -and $count -lt $maxRows) {
    $hoursFromNow = [Math]::Round(($hourNow - $t).TotalHours)
    $status = 'NORMAL'
    $signal = -70
    if ($dev -eq 306) {
      $signal = -88
      if ($hoursFromNow -le 3) { $status = 'OFFLINE'; $signal = $null }
    }
    if ($dev -eq 303) { $signal = -62 }
    $battery = 'NULL'
    if ($dev -eq 303) { $battery = [string][Math]::Max(15, 95 - [int]($hoursFromNow / 2)) }
    $signalSql = if ($null -eq $signal) { 'NULL' } else { [string]$signal }
    $statusId = 8900000000000000000L + [long]$dev * 1000000L + [long]$hoursFromNow
    $stamp = $t.ToString('yyyy-MM-dd HH:mm:ss')
    [void]$sb.AppendLine("INSERT INTO ops_device_status (status_id, device_id, region_id, collect_at, run_status, battery_pct, signal_strength, source_type, created_at) VALUES ($statusId, $dev, $($deviceRegion[$dev]), '$stamp', '$status', $battery, $signalSql, '$($deviceSource[$dev])', UTC_TIMESTAMP()) ON DUPLICATE KEY UPDATE ops_device_status.status_id = ops_device_status.status_id;")
    $t = $t.AddHours(1)
    $count++
  }
  Write-Host ("  设备 {0}: 补 {1} 行（{2} → {3}）" -f $dev, $count, $start.ToString('MM-dd HH:mm'), $t.AddHours(-1).ToString('MM-dd HH:mm'))
}

# ---------------- 3) 通知回执 ----------------
[void]$sb.AppendLine('-- 3) 通知回执：补 sent_at；已结案的通知置 ACKED')
[void]$sb.AppendLine(@'
UPDATE warn_notification n
  JOIN warn_record w ON w.warn_id = n.warn_id
   SET n.sent_at = DATE_ADD(w.triggered_at, INTERVAL 2 MINUTE),
       n.created_at = DATE_ADD(w.triggered_at, INTERVAL 2 MINUTE)
 WHERE n.sent_at IS NULL;

UPDATE warn_notification n
  JOIN warn_record w ON w.warn_id = n.warn_id
   SET n.recv_status = 'ACKED',
       n.ack_at = DATE_ADD(n.sent_at, INTERVAL 6 MINUTE),
       n.retry_count = 0
 WHERE w.handle_status = 'CLOSED'
   AND n.ack_at IS NULL;

UPDATE warn_notification n
  JOIN warn_record w ON w.warn_id = n.warn_id
   SET n.recv_status = 'SENT'
 WHERE w.handle_status <> 'CLOSED'
   AND n.recv_status = 'PENDING'
   AND n.sent_at IS NOT NULL;
'@)

$sqlPath = Join-Path $env:TEMP 'lincao_refresh_demo.sql'
[System.IO.File]::WriteAllText($sqlPath, $sb.ToString(), (New-Object System.Text.UTF8Encoding($false)))
Run-SqlFile $sqlPath | Out-Null
Remove-Item $sqlPath -Force -ErrorAction SilentlyContinue

# ---------------- 自检 ----------------
Write-Host ''
Write-Host '=== 刷新结果 ==='
Cmd-Scalar "SELECT CONCAT('模拟监测最新: ', DATE_FORMAT(MAX(collect_at), '%Y-%m-%d %H:%i'), '  行数: ', COUNT(*)) FROM env_monitor_data WHERE source_type='SIMULATED';" | Write-Host
Cmd-Scalar "SELECT CONCAT('设备状态最新: ', DATE_FORMAT(MAX(collect_at), '%Y-%m-%d %H:%i'), '  行数: ', COUNT(*)) FROM ops_device_status;" | Write-Host
Cmd-Scalar "SELECT CONCAT('当前在线/离线: ', SUM(run_status='NORMAL'), ' 正常 / ', SUM(run_status='OFFLINE'), ' 离线 (最新小时)') FROM ops_device_status WHERE collect_at = (SELECT MAX(collect_at) FROM ops_device_status);" | Write-Host
Cmd-Scalar "SELECT CONCAT('离线视图: ', COUNT(*), ' 台；最近上报: ', IFNULL(DATE_FORMAT(MAX(last_reported_at), '%Y-%m-%d %H:%i'), '无'), '；离线小时: ', IFNULL(MAX(offline_hours), 0)) FROM v_ops_offline_device;" | Write-Host
Cmd-Scalar "SELECT CONCAT('通知确认: ', SUM(recv_status='ACKED'), ' 已确认 / ', COUNT(*), ' 总数') FROM warn_notification;" | Write-Host
Write-Host ''
Write-Host 'RESULT: OK'
