param([string]$StateDirectory = (Join-Path $env:LOCALAPPDATA 'LinCaoHost'))

$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Path $StateDirectory -Force | Out-Null
$pfxPath = Join-Path $StateDirectory 'lan-certificate.pfx'
$passwordPath = Join-Path $StateDirectory 'lan-certificate-password.txt'
if (!(Test-Path -LiteralPath $pfxPath) -or !(Test-Path -LiteralPath $passwordPath)) {
    $certificate = New-SelfSignedCertificate -DnsName 'lincao-lan.local' -Type SSLServerAuthentication `
        -CertStoreLocation 'Cert:\CurrentUser\My' -KeyExportPolicy Exportable -NotAfter (Get-Date).AddYears(3)
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $bytes = New-Object byte[] 32
        $random.GetBytes($bytes)
        $password = ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force
    }
    finally {
        $random.Dispose()
    }
    Export-PfxCertificate -Cert $certificate -FilePath $pfxPath -Password $password | Out-Null
    ConvertFrom-SecureString $password | Set-Content -LiteralPath $passwordPath -Encoding ASCII
}

$credential = [pscredential]::new('lincao-lan', (ConvertTo-SecureString (Get-Content -LiteralPath $passwordPath -Raw).Trim()))
$certificate = [Security.Cryptography.X509Certificates.X509Certificate2]::new(
    $pfxPath, $credential.GetNetworkCredential().Password,
    [Security.Cryptography.X509Certificates.X509KeyStorageFlags]::EphemeralKeySet)
$hasher = [Security.Cryptography.SHA256]::Create()
try {
    [BitConverter]::ToString($hasher.ComputeHash($certificate.RawData)).Replace('-', '')
}
finally {
    $hasher.Dispose()
    $certificate.Dispose()
}
