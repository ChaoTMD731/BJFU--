param(
  [Parameter(Mandatory = $true)][string]$Repo,
  [int]$Port = 3307
)

$ErrorActionPreference = 'Continue'
if (Get-Variable -Name PSNativeCommandUseErrorActionPreference -ErrorAction SilentlyContinue) { $PSNativeCommandUseErrorActionPreference = $false }

$bin = 'C:\Program Files\MySQL\MySQL Server 8.0\bin'
$m = "$bin\mysql.exe"
$margs = @('-h127.0.0.1', "-P$Port", '-uroot', '--default-character-set=utf8mb4')

function Section($id, $title) {
  Write-Host ''
  Write-Host ('=' * 72)
  Write-Host ("===== $id  $title")
  Write-Host ("time: " + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss') + "   host: " + $env:COMPUTERNAME + "   mysql: 8.0.36")
  Write-Host ('=' * 72)
}

function Run-Sql($sql, $label) {
  Write-Host ("--- " + $label)
  $sql | & $m @margs lincao 2>&1
}

# ---------------------------------------------------------------- E09
Section 'E09' 'region snapshot avoids the non-sargable interval join (EXPLAIN)'
Write-Host '--- fact table size'
& $m @margs -N -B lincao -e "SELECT COUNT(*) AS rows_cnt FROM env_monitor_data;" 2>&1
Write-Host ''
Write-Host '--- A) WITH region_id snapshot: filter region + time  -> expect type=range, key=idx_md_region_time'
& $m @margs -t lincao -e "EXPLAIN SELECT AVG(m.metric_value) FROM env_monitor_data m WHERE m.region_id=201 AND m.collect_at>='2024-01-01' AND m.collect_at<'2024-02-01';" 2>&1
Write-Host ''
Write-Host '--- B) WITHOUT snapshot: only interval JOIN on deployment -> expect type=ALL on m'
& $m @margs -t lincao -e "EXPLAIN SELECT AVG(m.metric_value) FROM env_monitor_data m JOIN core_sensor s ON s.sensor_id=m.sensor_id JOIN core_device_deployment d ON d.device_id=s.device_id AND m.collect_at>=d.start_at AND (d.end_at IS NULL OR m.collect_at<d.end_at) WHERE d.region_id=201;" 2>&1
Write-Host ''
Write-Host '--- conclusion: A uses idx_md_region_time (range); B scans the whole fact table (ALL)'
Write-Host '    => this is why env_monitor_data stores region_id as a snapshot (#8 decision)'

# ---------------------------------------------------------------- E10
Section 'E10' 'one person can own multiple regions'
Run-Sql "SELECT person_id, region_id, duty_type FROM v_person_current_regions WHERE person_id = 104 ORDER BY region_id;" 'v_person_current_regions for person 104'

# ---------------------------------------------------------------- E11
Section 'E11' 'declarative constraints (no trigger)'
Write-Host '--- core_sensor: composite FK guarantees subtype match'
& $m @margs lincao -e "SHOW CREATE TABLE core_sensor\G" 2>&1 | Select-String -Pattern 'CONSTRAINT|UNIQUE KEY|KEY `idx' | Select-Object -First 6
Write-Host '--- core_device_deployment: generated column + unique index implements partial-unique'
& $m @margs lincao -e "SHOW CREATE TABLE core_device_deployment\G" 2>&1 | Select-String -Pattern 'open_flag|uk_dep_open|ck_dep_interval' | Select-Object -First 6

# ---------------------------------------------------------------- E12a
Section 'E12a' 'migrations and seed are repeatable + object counts'
foreach ($f in @('db\migrations\V001__core.sql', 'db\migrations\V010__env.sql', 'db\seed\V090__seed.sql')) {
  $p = Join-Path $Repo $f
  $sql = Get-Content -LiteralPath $p -Raw -Encoding UTF8
  $sql | & $m @margs lincao 2>&1 | Out-Null
  if ($LASTEXITCODE -eq 0) { Write-Host "OK  : re-apply $f" } else { Write-Host "FAIL: re-apply $f" }
}
& $m @margs -t -e "SELECT table_type, COUNT(*) AS cnt FROM information_schema.tables WHERE table_schema='lincao' GROUP BY table_type;" 2>&1

# ---------------------------------------------------------------- E12b
Section 'E12b' 'six dirty-data cases must be rejected'
$names = @(
  'bad region_type',
  'second open deployment for device 301',
  'second PRIMARY owner for region 201',
  'sensor attached to ALARM device 303',
  'bad duty_type BOSS',
  'camera carries TEMP metric'
)
$sqls = @(
  "INSERT INTO core_region (region_id,region_code,region_name,region_type,org_id,longitude,latitude) VALUES (999901,'BAD','x','GRASSLAND',1,116.0,40.0);",
  "INSERT INTO core_device_deployment (deploy_id,device_id,region_id,start_at) VALUES (999902,301,202,'2026-01-01 00:00:00');",
  "INSERT INTO core_region_owner (assign_id,region_id,person_id,duty_type,start_at) VALUES (999903,201,104,'PRIMARY','2026-01-01 00:00:00');",
  "INSERT INTO core_sensor (sensor_id,sensor_code,device_id,device_type,metric_type) VALUES (999904,'SEN-BAD',303,'SENSOR','TEMP');",
  "INSERT INTO core_region_owner (assign_id,region_id,person_id,duty_type,start_at) VALUES (999905,204,103,'BOSS','2026-01-01 00:00:00');",
  "INSERT INTO core_sensor (sensor_id,sensor_code,device_id,device_type,metric_type) VALUES (999906,'SEN-BAD2',302,'CAMERA','TEMP');"
)
for ($i = 0; $i -lt $sqls.Count; $i++) {
  $o = $sqls[$i] | & $m @margs lincao 2>&1
  if ($LASTEXITCODE -ne 0) {
    $msg = ($o | Where-Object { $_ -match 'ERROR' } | Select-Object -First 1)
    Write-Host ("REJECTED: " + $names[$i])
    if ($msg) { Write-Host ("   " + $msg) }
  } else {
    Write-Host ("ACCEPTED(!): " + $names[$i])
  }
}

# ---------------------------------------------------------------- E12c
Section 'E12c' 'as-of / multi-role / one-person-many-regions'
Write-Host '--- device 301 location at 2026-03-01 (expect 202)'
& $m @margs -N -B lincao -e "SELECT region_id FROM core_device_deployment WHERE device_id=301 AND start_at<='2026-03-01 00:00:00' AND (end_at IS NULL OR end_at>'2026-03-01 00:00:00');" 2>&1
Write-Host '--- device 301 location at 2026-08-01 (expect 201)'
& $m @margs -N -B lincao -e "SELECT region_id FROM core_device_deployment WHERE device_id=301 AND start_at<='2026-08-01 00:00:00' AND (end_at IS NULL OR end_at>'2026-08-01 00:00:00');" 2>&1
Write-Host '--- regions of person 104 (expect 203,204)'
& $m @margs -N -B lincao -e "SELECT GROUP_CONCAT(region_id ORDER BY region_id) FROM v_person_current_regions WHERE person_id=104;" 2>&1
Write-Host '--- accounts having role RANGER (expect 702,703)'
& $m @margs -N -B lincao -e "SELECT GROUP_CONCAT(a.account_id ORDER BY a.account_id) FROM platform_account a JOIN platform_account_role ar ON ar.account_id=a.account_id JOIN platform_role r ON r.role_id=ar.role_id WHERE r.role_code='RANGER';" 2>&1
Write-Host '--- roles of account 702 (expect DATA_ADMIN,RANGER)'
& $m @margs -N -B lincao -e "SELECT GROUP_CONCAT(r.role_code ORDER BY r.role_code) FROM platform_account_role ar JOIN platform_role r ON r.role_id=ar.role_id WHERE ar.account_id=702;" 2>&1

Write-Host ''
Write-Host ('=' * 72)
Write-Host ("ALL SECTIONS DONE at " + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'))
Write-Host 'screenshot each ===== Exx ===== block; do not crop the timestamp line'
Write-Host ('=' * 72)
