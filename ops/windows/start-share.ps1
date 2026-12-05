param(
    [Parameter(Mandatory)][uri]$PublicUrl,
    [string]$LanAddress,
    [switch]$PrepareOnly
)

$ErrorActionPreference = 'Stop'
if (!$PublicUrl.IsAbsoluteUri -or $PublicUrl.Scheme -ne 'https' -or $PublicUrl.AbsolutePath -ne '/' -or
    $PublicUrl.UserInfo -or $PublicUrl.Query -or $PublicUrl.Fragment) {
    throw 'PublicUrl must be the HTTPS origin assigned by ngrok.'
}

$ngrok = (Get-Command ngrok.exe -CommandType Application).Source
$hostState = Join-Path $env:LOCALAPPDATA 'LinCaoHost'
$accessCodePath = Join-Path $hostState 'remote-access-security-code.txt'
New-Item -ItemType Directory -Path $hostState -Force | Out-Null
$oldCodePath = Join-Path $hostState 'team-access-code.txt'
if (!(Test-Path -LiteralPath $accessCodePath) -and (Test-Path -LiteralPath $oldCodePath -PathType Leaf)) {
    Copy-Item -LiteralPath $oldCodePath -Destination $accessCodePath
}
if (!(Test-Path -LiteralPath $accessCodePath -PathType Leaf)) {
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $bytes = New-Object byte[] 18
        $random.GetBytes($bytes)
        $newCode = [Convert]::ToBase64String($bytes).Replace('+', '-').Replace('/', '_')
        [IO.File]::WriteAllText($accessCodePath, $newCode)
    }
    finally {
        $random.Dispose()
    }
}
$accessCode = [IO.File]::ReadAllText($accessCodePath).Trim()
if ($accessCode -cnotmatch '\A[A-Za-z0-9_-]{24}\z') {
    throw "The remote access security code has an invalid format: $accessCodePath"
}

$header = 'x-lincao-access'
$policyPath = Join-Path $hostState 'traffic-policy.json'
$policy = @{
    on_http_request = @(
        @{
            expressions = @("!('$header' in req.headers) || req.headers['$header'] != ['$accessCode']")
            actions = @(@{ type = 'custom-response'; config = @{
                status_code = 403
                headers = @{ 'content-type' = 'application/json; charset=utf-8' }
                body = (@{ code = 'SHARE_0403'; message = 'Remote access security code is missing or incorrect. Reopen the client and enter the code.' } | ConvertTo-Json -Compress)
            } })
        },
        @{
            expressions = @("!(req.url.path.startsWith('/api/v1/') || req.url.path == '/actuator/health')")
            actions = @(@{ type = 'custom-response'; config = @{ status_code = 404; body = 'Not Found' } })
        },
        @{ actions = @(@{ type = 'remove-headers'; config = @{ headers = @($header) } }) }
    )
}
[IO.File]::WriteAllText($policyPath, ($policy | ConvertTo-Json -Depth 10))

if ($PrepareOnly) {
    Write-Host "Sharing configuration prepared. Remote access security code file: $accessCodePath"
    return
}

$apiUrl = 'http://127.0.0.1:8080'
function Test-ApiHealth {
    try {
        (Invoke-RestMethod -Uri "$apiUrl/actuator/health" -TimeoutSec 2 -UseBasicParsing).status -eq 'UP'
    }
    catch {
        $false
    }
}

if (!(Test-ApiHealth)) {
    $starter = Join-Path $PSScriptRoot 'start-api.ps1'
    $api = Start-Process -FilePath (Join-Path $PSHOME 'powershell.exe') -WindowStyle Hidden -PassThru `
        -ArgumentList '-NoProfile', '-File', ('"' + $starter + '"') `
        -RedirectStandardOutput (Join-Path $hostState 'api.log') `
        -RedirectStandardError (Join-Path $hostState 'api-error.log')
    $ready = $false
    $deadline = (Get-Date).AddSeconds(60)
    do {
        Start-Sleep -Seconds 1
        $ready = Test-ApiHealth
    } until ($ready -or $api.HasExited -or (Get-Date) -ge $deadline)
    if (!$ready) {
        throw "The LinCao API is unavailable. See $hostState\api.log and api-error.log."
    }
}

$lanGateway = $null
if ($LanAddress) {
    $address = Get-NetIPAddress -AddressFamily IPv4 -IPAddress $LanAddress -ErrorAction SilentlyContinue |
        Select-Object -First 1
    $profile = if ($address) { Get-NetConnectionProfile -InterfaceIndex $address.InterfaceIndex -ErrorAction SilentlyContinue }
    if ($profile.NetworkCategory -eq 'Private') {
        try {
            $node = (Get-Command node.exe -CommandType Application).Source
            & (Join-Path $PSScriptRoot 'prepare-lan.ps1') -StateDirectory $hostState | Out-Null
            $pfxPath = Join-Path $hostState 'lan-certificate.pfx'
            $password = ConvertTo-SecureString (Get-Content -LiteralPath (Join-Path $hostState 'lan-certificate-password.txt') -Raw).Trim()
            $env:LINCAO_LAN_CERTIFICATE_PASSWORD = [pscredential]::new('lincao-lan', $password).GetNetworkCredential().Password
            $lanScript = Join-Path $PSScriptRoot 'lan-gateway.cjs'
            $lanGateway = Start-Process -FilePath $node -ArgumentList @(
                ('"' + $lanScript + '"'), $LanAddress, $address.PrefixLength, '8443', ('"' + $pfxPath + '"')
            ) -NoNewWindow -PassThru
        }
        catch {
            Write-Warning "Local HTTPS could not start. Remote access is still available: $($_.Exception.Message)"
        }
        finally {
            Remove-Item Env:LINCAO_LAN_CERTIFICATE_PASSWORD -ErrorAction SilentlyContinue
        }
    }
    else {
        Write-Host 'Local HTTPS is disabled on public networks or when the configured LAN address is unavailable.'
    }
}

try {
    Write-Host "LinCao API is ready at $apiUrl"
    Write-Host "Remote endpoint: $($PublicUrl.AbsoluteUri)"
    Write-Host "Share the remote access security code privately: $accessCodePath"
    Write-Host 'Keep this window open while the team is using the application.'
    & $ngrok http $apiUrl --url $PublicUrl.AbsoluteUri.TrimEnd('/') --inspect=false --traffic-policy-file $policyPath
    if ($LASTEXITCODE -ne 0) {
        throw "ngrok exited with code $LASTEXITCODE."
    }
}
finally {
    if ($lanGateway -and !$lanGateway.HasExited) { $lanGateway.Kill() }
}
