param(
    [string]$OutputDirectory,
    [ValidateRange(1025, 65534)]
    [int]$ClientPort = 5599,
    [uri]$BackendUrl = 'http://127.0.0.1:8080',
    [switch]$RequireAccessCode,
    [uri]$LanBackendUrl,
    [ValidatePattern('^[0-9a-fA-F]{64}$')]
    [string]$LanCertificateSha256
)

$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$web = Join-Path $repo 'web'
if (!$OutputDirectory) {
    $OutputDirectory = Join-Path $repo 'dist/LinCaoClient-Windows'
}
$output = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory)
$zip = $output + '.zip'
if ((Test-Path -LiteralPath $output) -or (Test-Path -LiteralPath $zip)) {
    throw '输出目录或 ZIP 已存在，请指定另一个 OutputDirectory。'
}
if (!$BackendUrl.IsAbsoluteUri -or $BackendUrl.Scheme -notin 'http','https' -or
    $BackendUrl.UserInfo -or $BackendUrl.Query -or $BackendUrl.Fragment) {
    throw 'BackendUrl 需要是普通的 HTTP/HTTPS 服务地址。'
}
if ($RequireAccessCode -and $BackendUrl.Scheme -ne 'https') {
    throw '非局域网访问身份验证安全码只能发送到 HTTPS 后端。'
}
if (($LanBackendUrl -or $LanCertificateSha256) -and
    (!$LanBackendUrl -or !$LanCertificateSha256 -or !$LanBackendUrl.IsAbsoluteUri -or
        $LanBackendUrl.Scheme -ne 'https' -or $LanBackendUrl.AbsolutePath -ne '/' -or
        $LanBackendUrl.UserInfo -or $LanBackendUrl.Query -or $LanBackendUrl.Fragment)) {
    throw '局域网直连需要 HTTPS 地址及对应证书的 SHA-256 指纹。'
}

$compiler = Join-Path $env:WINDIR 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
$typescript = Join-Path $web 'node_modules/typescript/bin/tsc'
$vite = Join-Path $web 'node_modules/vite/bin/vite.js'
if (!(Test-Path -LiteralPath $compiler -PathType Leaf)) {
    throw '找不到 Windows .NET Framework C# 编译器。'
}
if (!(Test-Path -LiteralPath $typescript -PathType Leaf) -or !(Test-Path -LiteralPath $vite -PathType Leaf)) {
    throw '请先在 web 下按锁文件安装前端依赖。'
}

New-Item -ItemType Directory -Path $output | Out-Null
Push-Location -LiteralPath $web
try {
    node $typescript -b
    if ($LASTEXITCODE -ne 0) { throw 'TypeScript 检查失败。' }
    node $vite build --mode desktop --outDir (Join-Path $output 'web')
    if ($LASTEXITCODE -ne 0) { throw 'Vite 生产构建失败。' }
}
finally {
    Pop-Location
}

$exe = Join-Path $output 'LinCaoClient.exe'
& $compiler '/nologo' '/target:exe' '/optimize+' '/codepage:65001' "/out:$exe" (Join-Path $PSScriptRoot 'Client.cs')
if ($LASTEXITCODE -ne 0) { throw 'Windows 启动器编译失败。' }

@(
    '# Windows 前端客户端配置'
    ('backend=' + $BackendUrl.AbsoluteUri.TrimEnd('/'))
    ('requireAccessCode=' + $RequireAccessCode.IsPresent.ToString().ToLowerInvariant())
    if ($LanBackendUrl) {
        ('lanBackend=' + $LanBackendUrl.GetLeftPart([UriPartial]::Authority))
        "lanCertificateSha256=$LanCertificateSha256"
    }
    "port=$ClientPort"
    'edge='
) | Set-Content -LiteralPath (Join-Path $output 'config.ini') -Encoding UTF8
$readme = @'
智慧林草系统 · Windows 前端客户端

先启动智慧林草后端，再双击 LinCaoClient.exe。客户端会自动打开工作台，
并连接 config.ini 中指定的后端。默认地址是 http://127.0.0.1:8080。

若后端部署在另一台电脑，修改 config.ini 的 backend 地址后重新打开客户端。
本地网页端口默认 5599，被占用时会自动选择可用端口。请以启动窗口显示的地址为准。
后端稍后就绪时，留在工作台重新登录即可。
保留 EXE、web 和 config.ini 在同一个目录。关闭启动窗口后退出客户端。
'@
if ($RequireAccessCode) {
    $readme = @'
智慧林草系统 · Windows 组员客户端

1. 解压整个 ZIP，双击 LinCaoClient.exe。
2. 局域网可安全直连时，工作台直接打开。直连不可用时，输入项目组长私下提供的
   「非局域网访问身份验证安全码」并按 Enter。
3. 进入工作台后，使用分配的业务账号登录。

校园或公共 Wi-Fi 可能禁止设备互访，此时会使用预设的远程 HTTPS 地址。
项目组长需要保持后端和共享窗口运行。组长局域网地址变化时，可在 config.ini 更新 lanBackend。
组员端无需安装 Java、Node.js 或 ngrok。保留 EXE、web 和 config.ini 在同一个目录。
关闭客户端启动窗口即可退出。
'@
}
$readme | Set-Content -LiteralPath (Join-Path $output '00-使用说明.txt') -Encoding UTF8

$commit = git -C $repo rev-parse HEAD
if ($LASTEXITCODE -ne 0) { throw '无法读取源码版本。' }
$changes = git -C $repo status --porcelain -- web apps/desktop/client
@(
    "source_baseline=$commit"
    "client_source_sha256=$((Get-FileHash -LiteralPath (Join-Path $PSScriptRoot 'Client.cs')).Hash)"
    "client_exe_sha256=$((Get-FileHash -LiteralPath $exe).Hash)"
    "local_client_changes=$([bool]$changes)"
) | Set-Content -LiteralPath (Join-Path $output 'VERSION.txt') -Encoding UTF8

Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::CreateFromDirectory($output, $zip, [IO.Compression.CompressionLevel]::Optimal, $true)
Get-Item -LiteralPath $zip
