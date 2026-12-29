#Requires -Version 5.1
# Only the reviewed lock-only interruption. Native keytool console prompts,
# public-certificate verification, never AAB signing, provider access or upload.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

if (-not $env:LOCALAPPDATA) { throw 'LOCALAPPDATA missing. Stop.' }
$root = [IO.Path]::GetFullPath((Split-Path -Parent (Split-Path -Parent $PSScriptRoot))).TrimEnd('\') + '\'
$dataDir = [IO.Path]::GetFullPath($env:LOCALAPPDATA)
$parent = Join-Path $dataDir 'SyriacPlatform'
$keyDir = Join-Path $parent 'OccasionsProductionUpload'
if (($keyDir.TrimEnd('\') + '\').StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Upload key must be outside the repository.'
}
$key = Join-Path $keyDir 'occasions-production-upload.p12'
$cert = Join-Path $keyDir 'occasions-production-upload.cer'
$lock = Join-Path $keyDir '.upload-key.lock'
$alias = 'occasionsproductionupload'
$subject = 'CN=SyriacPlatform Occasions Production Upload'

function Assert-PlainDirectory([string]$Path) {
    $item = Get-Item -LiteralPath $Path -Force -ErrorAction Stop
    if (-not $item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw 'Unexpected directory. Preserve existing local files.'
    }
}
function Assert-PlainFile([string]$Path) {
    $item = Get-Item -LiteralPath $Path -Force -ErrorAction Stop
    if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $item.Length -le 0) {
        throw 'Unexpected local file. Preserve existing local files.'
    }
}
function Assert-NoActiveOperation {
    $active = @(Get-CimInstance Win32_Process -ErrorAction Stop | Where-Object {
        $_.Name -in @('node.exe','keytool.exe','java.exe') -and
        ($_.CommandLine -like '*initialize-production-upload-key.mjs*' -or
         $_.CommandLine -like '*occasions-production-upload.p12*')
    })
    if ($active.Count -ne 0) { throw 'A key operation is still running. Do not interrupt or replace its files.' }
}
function Assert-ExactInterruptedEmptyAttempt {
    Assert-PlainDirectory $dataDir
    Assert-PlainDirectory $parent
    Assert-PlainDirectory $keyDir
    Assert-PlainDirectory $lock
    $items = @(Get-ChildItem -LiteralPath $keyDir -Force)
    if ($items.Count -ne 1 -or $items[0].Name -cne '.upload-key.lock' -or
        @(Get-ChildItem -LiteralPath $lock -Force).Count -ne 0) {
        throw 'Expected ONLY the empty prior lock; preserve all existing state.'
    }
    Assert-NoActiveOperation
}

# The same native direct-invocation pattern already used for the fixture
# upload key. No subprocess/pipeline contains the password.
$candidates = @()
if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME 'bin\keytool.exe') }
if ($env:ProgramFiles) { $candidates += (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr\bin\keytool.exe') }
$command = Get-Command keytool.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
if ($null -ne $command) { $candidates += $command.Source }
$keytool = $candidates | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
if (-not $keytool) { throw 'keytool missing. Use the Android Studio JDK.' }
$node = Get-Command node.exe -CommandType Application -ErrorAction Stop | Select-Object -First 1
$review = Join-Path $PSScriptRoot 'initialize-production-upload-key.mjs'
Assert-PlainFile $review

Assert-ExactInterruptedEmptyAttempt
$guard = Join-Path $parent 'OccasionsProductionUploadRecovery.lock'
New-Item -ItemType Directory -Path $guard -ErrorAction Stop | Out-Null
$changed = $false
$completed = $false
try {
    Assert-ExactInterruptedEmptyAttempt
    Write-Host 'MADDONO PRODUCTION UPLOAD RECOVERY PRECHECK / EMPTY LEGACY LOCK ONLY / NO ACTIVE KEY OPERATION'
    Write-Host 'Preserve the empty interrupted lock in a separate local archive; create only the missing upload identity for org.syriacplatform. No concurrent key operations.'
    if ((Read-Host 'Type RECOVER EMPTY MADDONO UPLOAD KEY to continue') -cne 'RECOVER EMPTY MADDONO UPLOAD KEY') {
        throw 'Cancelled. No local identity changed.'
    }
    Assert-ExactInterruptedEmptyAttempt
    $archive = Join-Path $parent ('OccasionsProductionUploadInterrupted-' + [Guid]::NewGuid().ToString('N'))
    [IO.Directory]::Move($lock, $archive)
    $changed = $true
    Write-Host 'PRIOR EMPTY LOCK PRESERVED'
    # Exclusive directory creation, not -Force, and verify no other file.
    New-Item -ItemType Directory -Path $lock -ErrorAction Stop | Out-Null
    Assert-PlainDirectory $lock
    $items = @(Get-ChildItem -LiteralPath $keyDir -Force)
    if ($items.Count -ne 1 -or $items[0].Name -cne '.upload-key.lock' -or
        @(Get-ChildItem -LiteralPath $lock -Force).Count -ne 0) {
        throw 'Local identity changed; preserve it.'
    }
    Assert-NoActiveOperation
    Write-Host 'Enter a new strong keystore password at the native keytool prompt, then confirm it. Never send it to chat.'
    & $keytool -genkeypair -alias $alias -keystore $key -storetype PKCS12 -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 10000 -dname $subject
    if ($LASTEXITCODE -ne 0) { throw 'Native key generation not confirmed.' }
    Assert-PlainFile $key
    if (Test-Path -LiteralPath $cert) { throw 'Public certificate exists. Refusing overwrite.' }
    Write-Host 'Enter the SAME password to export the public certificate.'
    $tempName = 'public-' + [Guid]::NewGuid().ToString('D') + '.tmp'
    $tempCert = Join-Path $keyDir $tempName
    if (Test-Path -LiteralPath $tempCert) { throw 'Temporary certificate exists.' }
    & $keytool -exportcert -alias $alias -keystore $key -storetype PKCS12 -file $tempCert
    if ($LASTEXITCODE -ne 0) { throw 'Native public certificate export not confirmed.' }
    Assert-PlainFile $key
    Assert-PlainFile $tempCert
    # No keytool or password prompt under Node. Read/validate only public DER.
    $nodePath = $node.Source
    $output = @(& $nodePath $review --inspect-local-public-export $tempName)
    if ($LASTEXITCODE -ne 0 -or $output.Count -ne 1 -or $output[0] -cnotmatch '^[0-9a-f]{64}$') {
        throw 'Public certificate verification refused.'
    }
    $fingerprint = $output[0]
    if (Test-Path -LiteralPath $cert) { throw 'Public certificate exists. Refusing overwrite.' }
    [IO.File]::Move($tempCert, $cert)
    Assert-PlainFile $cert
    if ((Get-FileHash -Algorithm SHA256 -LiteralPath $cert).Hash.ToLowerInvariant() -cne $fingerprint) {
        throw 'Public certificate readback refused.'
    }
    [IO.Directory]::Delete($lock, $false)
    $completed = $true
} finally {
    # Never delete or regenerate keys. Preserve the prior archive and the new
    # lock/partial export if interrupted. Delete only the owned empty guard
    # after success or if we never moved the interrupted lock.
    if ($completed -or -not $changed) { [IO.Directory]::Delete($guard, $false) }
    else { Write-Host 'STOP: Preserve existing local files and recovery lock. Do not retry blindly.' }
}
Write-Host 'PRODUCTION APP ID: org.syriacplatform'
Write-Host "PRODUCTION PUBLIC UPLOAD CERTIFICATE SHA256: $fingerprint"
Write-Host "PRODUCTION PUBLIC CERTIFICATE: $cert"
Write-Host "PRODUCTION PRIVATE KEY LOCAL ONLY: $key"
Write-Host 'MADDONO PRODUCTION UPLOAD KEY READY / AAB NOT SIGNED / NOT UPLOADED / NO PLAY OR CLOUD CHANGE'
