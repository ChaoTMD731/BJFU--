param(
    [string]$ListenAddress = '127.0.0.1',
    [ValidateRange(1024, 65535)]
    [int]$Port = 8080,
    [string]$MySqlDataDirectory = 'D:\lincao\mysql-master'
)

$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$jar = Join-Path $repo 'apps/api/target/lincao-api-0.1.0.jar'
$java = (Get-Command java.exe -CommandType Application).Source
$apiUrl = "http://${ListenAddress}:$Port"

if (!(Test-Path -LiteralPath $jar -PathType Leaf)) {
    throw "Backend JAR is missing: $jar"
}

$listener = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
if ($listener) {
    $matchingListener = $listener | Where-Object LocalAddress -eq $ListenAddress
    foreach ($connection in $matchingListener) {
        $owner = Get-CimInstance Win32_Process -Filter "ProcessId=$($connection.OwningProcess)"
        if ($owner.Name -eq 'java.exe' -and $owner.CommandLine -like "*$jar*") {
            $health = Invoke-RestMethod -Uri "$apiUrl/actuator/health" -TimeoutSec 5 -UseBasicParsing
            if ($health.status -eq 'UP') {
                Write-Host "LinCao API is already running at $apiUrl"
                return
            }
        }
    }
    throw "Port $Port is in use. Check the existing process before starting another backend."
}

$dbPort = 3307
$dbListener = Get-NetTCPConnection -State Listen -LocalPort $dbPort -ErrorAction SilentlyContinue
if (!$dbListener) {
    $mysqlBase = Join-Path $env:ProgramFiles 'MySQL/MySQL Server 8.0'
    $mysqld = Join-Path $mysqlBase 'bin/mysqld.exe'
    if (!(Test-Path -LiteralPath $mysqld -PathType Leaf) -or
        !(Test-Path -LiteralPath (Join-Path $MySqlDataDirectory 'ibdata1') -PathType Leaf) -or
        !(Test-Path -LiteralPath (Join-Path $MySqlDataDirectory 'lincao') -PathType Container)) {
        throw "The existing LinCao MySQL installation or data directory was not found: $MySqlDataDirectory"
    }

    Write-Host "Starting the existing LinCao MySQL database on 127.0.0.1:$dbPort"
    $dbProcess = Start-Process -FilePath $mysqld -WindowStyle Hidden -PassThru -ArgumentList @(
        "--basedir=`"$mysqlBase`"",
        "--datadir=`"$MySqlDataDirectory`"",
        "--port=$dbPort",
        '--bind-address=127.0.0.1',
        '--mysqlx=0',
        '--console'
    )
    $deadline = (Get-Date).AddSeconds(30)
    do {
        Start-Sleep -Milliseconds 500
        if ($dbProcess.HasExited) {
            throw "MySQL exited during startup. Check the error log in $MySqlDataDirectory"
        }
        $dbListener = Get-NetTCPConnection -State Listen -LocalPort $dbPort -ErrorAction SilentlyContinue |
            Where-Object OwningProcess -eq $dbProcess.Id
    } until ($dbListener -or (Get-Date) -ge $deadline)
    if (!$dbListener) {
        throw "MySQL did not start listening on 127.0.0.1:$dbPort within 30 seconds."
    }
}

Write-Host "Starting LinCao API at $apiUrl. Keep this window open while using the service."
Push-Location -LiteralPath $repo
try {
    & $java '-Duser.timezone=UTC' '-jar' $jar "--server.address=$ListenAddress" "--server.port=$Port"
    if ($LASTEXITCODE -ne 0) {
        throw "LinCao API exited with code $LASTEXITCODE."
    }
}
finally {
    Pop-Location
}
