#Requires -Version 5.1
# Dedicated Play Commerce test upload key only. No AAB signing or upload.
[CmdletBinding()]
param([switch]$ResumePublicCertificate)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

if (-not $env:LOCALAPPDATA) { throw 'LOCALAPPDATA is missing. Stop.' }
$root = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot)).TrimEnd('\') + '\'
$keyDir = [IO.Path]::GetFullPath((Join-Path $env:LOCALAPPDATA 'SyriacPlatform\PlayCommerceFixtureUpload'))
if (($keyDir.TrimEnd('\') + '\').StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Upload key must be outside the repository.'
}
$key = Join-Path $keyDir 'commerce-fixture-upload.p12'
$cert = Join-Path $keyDir 'commerce-fixture-upload.cer'
$alias = 'commercefixtureupload'

# Prefer the same local JDK locations as the bundle inspector.
$candidates = @()
if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME 'bin\keytool.exe') }
if ($env:ProgramFiles) {
    $candidates += (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr\bin\keytool.exe')
}
$command = Get-Command keytool.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
if ($null -ne $command) { $candidates += $command.Source }
$keytool = $candidates | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
if (-not $keytool) { throw 'keytool missing. Set JAVA_HOME to the Android Studio JDK.' }

if (Test-Path -LiteralPath $cert) { throw 'Public certificate already exists. No key or certificate overwritten.' }
if ($ResumePublicCertificate) {
    if (-not (Test-Path -LiteralPath $key -PathType Leaf)) {
        throw 'No existing fixture upload key to resume. Stop.'
    }
    Write-Host 'PLAY INTERNAL RESUME PUBLIC CERTIFICATE ONLY'
} else {
    if (Test-Path -LiteralPath $key) { throw 'Fixture upload key already exists. No overwrite or replacement.' }
    New-Item -ItemType Directory -Path $keyDir -Force | Out-Null
    Write-Host 'PLAY INTERNAL GENERATING DEDICATED UPLOAD KEY'
    Write-Host 'Enter a new strong keystore password at the keytool prompt. Do not paste it into a command.'
    & $keytool -genkeypair -alias $alias -keystore $key -storetype PKCS12 -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 10000 -dname 'CN=SyriacPlatform Commerce Test Upload'
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $key -PathType Leaf)) {
        throw 'Key generation not confirmed. No signing or upload. Do not overwrite an existing key.'
    }
}
Write-Host 'Enter the same keystore password when requested to export the PUBLIC certificate.'
$tempCert = Join-Path $keyDir ("public-" + [Guid]::NewGuid().ToString('N') + ".tmp")
try {
    & $keytool -exportcert -alias $alias -keystore $key -storetype PKCS12 -file $tempCert
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $tempCert -PathType Leaf)) {
        throw 'Public certificate export failed. Keep the key; resume only after reviewing the error.'
    }
    if (Test-Path -LiteralPath $cert) { throw 'Public certificate already exists. Stop.' }
    Move-Item -LiteralPath $tempCert -Destination $cert
} finally {
    if (Test-Path -LiteralPath $tempCert -PathType Leaf) { Remove-Item -LiteralPath $tempCert -Force }
}
$fingerprint = (Get-FileHash -Algorithm SHA256 -LiteralPath $cert).Hash.ToLowerInvariant()
Write-Host "PLAY INTERNAL PUBLIC UPLOAD CERTIFICATE SHA256: $fingerprint"
Write-Host "PLAY INTERNAL PUBLIC CERTIFICATE: $cert"
Write-Host "PLAY INTERNAL PRIVATE KEY LOCAL ONLY: $key"
Write-Host 'PLAY INTERNAL DEDICATED UPLOAD KEY READY / AAB NOT SIGNED / NOT UPLOADED'
