#Requires -Version 5.1
# One explicit local signing action; only the reviewed retained unsigned AAB.
# No Gradle, upload, cloud, publishing, or entitlement operation.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$candidate = Join-Path (Split-Path -Parent $repo) ((Split-Path -Leaf $repo) + '-v3-candidate-2')
$build = Join-Path $candidate 'platform\androidApp\build'
$bundle = Join-Path $build 'outputs\bundle\release\androidApp-release.aab'
$out = Join-Path $build 'held-signed-v3'
$pending = Join-Path $out 'pending-upload-signed.aab'
$signed = Join-Path $out 'Maddono-v3-upload-signed.aab'
$export = Join-Path $out 'keystore-public.cer'
$audit = Join-Path $PSScriptRoot 'Review-RetainedRealAppV3.ps1'
$signedAudit = Join-Path $PSScriptRoot 'HeldRealAppV3SignedAudit.java'
$unsignedPin = '95e32d00d2316d80cbc488e9c5080d8a74c1d0e197c09a9145ff1e1c3d8932fa'
$certPin = '99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd'
$alias = 'occasionsproductionupload'
$acceptedAudit = '61b9ee15c94b5c45aaf2fa31926208a33d6c5d09'
# Operator inventory reviewed and accepted in OccasionRealAppInternalIntegrity.md.

function Assert-PlainDirectory([string]$Path) {
    $item = Get-Item -Force -LiteralPath $Path
    if (-not $item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw 'STOP: Unexpected directory. Preserve local state.'
    }
}
function Assert-PlainFile([string]$Path, [long]$Max) {
    $item = Get-Item -Force -LiteralPath $Path
    if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -or
        $item.Length -le 0 -or $item.Length -gt $Max) {
        throw 'STOP: Unexpected local file. Preserve local state.'
    }
}
function Hash([string]$Path) {
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}
function Assert-CleanSource {
    $status = @(& git -C $repo status --porcelain)
    if ($LASTEXITCODE -ne 0 -or $status.Count -ne 0) { throw 'STOP: Worktree must be clean.' }
    $now = @(& git -C $repo rev-parse HEAD)
    if ($LASTEXITCODE -ne 0 -or $now.Count -ne 1 -or $now[0] -cne $head) {
        throw 'STOP: Source commit changed. Preserve outputs.'
    }
}
function Assert-Original {
    $built = @(& git -C $candidate rev-parse HEAD)
    if ($LASTEXITCODE -ne 0 -or $built.Count -ne 1 -or $built[0] -cne '7b5fa176763446885bb984cd58efef7c030ff373') {
        throw 'STOP: Retained V3 build source differs.'
    }
    Assert-PlainFile $bundle 15025022
    if ((Get-Item -LiteralPath $bundle).Length -ne 15025022 -or (Hash $bundle) -cne $unsignedPin) {
        throw 'STOP: Unsigned pinned AAB differs. Do not rebuild.'
    }
}
function Assert-UploadIdentity {
    Assert-PlainDirectory $localData
    Assert-PlainDirectory $parent
    Assert-PlainDirectory $keyDir
    Assert-PlainFile $key 1048576
    Assert-PlainFile $cert 65536
    if ((Hash $cert) -cne $certPin -or (Hash $key) -cne $keyHash) {
        throw 'STOP: Upload identity differs. Preserve both key and certificate.'
    }
    if ((Test-Path -LiteralPath (Join-Path $keyDir '.upload-key.lock')) -or
        (Test-Path -LiteralPath (Join-Path $parent 'OccasionsProductionUploadRecovery.lock'))) {
        throw 'STOP: Upload-key lock exists. Preserve it.'
    }
    $active = @(Get-CimInstance Win32_Process -ErrorAction Stop | Where-Object {
        $_.Name -in @('node.exe','keytool.exe','java.exe','jarsigner.exe') -and
        ($_.CommandLine -like '*initialize-production-upload-key.mjs*' -or
         $_.CommandLine -like '*occasions-production-upload.p12*')
    })
    if ($active.Count -ne 0) { throw 'STOP: Another upload-key operation is active.' }
}

$headOutput = @(& git -C $repo rev-parse HEAD)
if ($LASTEXITCODE -ne 0 -or $headOutput.Count -ne 1 -or $headOutput[0] -cnotmatch '^[0-9a-f]{40}$') {
    throw 'STOP: Cannot verify source commit.'
}
$head = $headOutput[0]
& git -C $repo merge-base --is-ancestor $acceptedAudit $head
if ($LASTEXITCODE -ne 0) { throw 'STOP: Source lacks the accepted retained audit.' }
Assert-CleanSource
if (-not $env:LOCALAPPDATA) { throw 'STOP: LOCALAPPDATA missing.' }
$localData = [IO.Path]::GetFullPath($env:LOCALAPPDATA)
$parent = Join-Path $localData 'SyriacPlatform'
$keyDir = Join-Path $parent 'OccasionsProductionUpload'
$repoRoot = [IO.Path]::GetFullPath($repo).TrimEnd('\') + '\'
if (($keyDir.TrimEnd('\') + '\').StartsWith($repoRoot,[StringComparison]::OrdinalIgnoreCase)) {
    throw 'STOP: Upload key must stay outside repository.'
}
$key = Join-Path $keyDir 'occasions-production-upload.p12'
$cert = Join-Path $keyDir 'occasions-production-upload.cer'
Assert-PlainDirectory $localData
Assert-PlainDirectory $parent
Assert-PlainDirectory $keyDir
Assert-PlainFile $key 1048576
$keyHash = Hash $key
Assert-UploadIdentity
Assert-PlainDirectory $build
Assert-Original
if (Test-Path -LiteralPath $out) { throw 'STOP: Prior signing output exists. Preserve it; do not retry blindly.' }
$jdk = $env:JAVA_HOME
if (-not $jdk) { $jdk = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr' }
$java = Join-Path $jdk 'bin\java.exe'
$keytool = Join-Path $jdk 'bin\keytool.exe'
$jarsigner = Join-Path $jdk 'bin\jarsigner.exe'
foreach ($tool in @($java,$keytool,$jarsigner)) {
    if (-not (Test-Path -LiteralPath $tool -PathType Leaf)) { throw 'STOP: Existing JDK java/keytool/jarsigner required.' }
}

# Run the already accepted unsigned-audit wrapper, without key/password access.
& $audit | Out-Null
Assert-CleanSource
Assert-Original
Write-Host "SIGN_SOURCE_COMMIT=$head"
Write-Host 'HELD MADDONO V3 SIGNING PRECHECK / EXACT UNSIGNED AAB / PINNED PUBLIC UPLOAD CERTIFICATE'
Write-Host 'Create only a new local signed copy of version 3. Original remains unsigned. No Play or cloud access. No concurrent build or key operation.'
if ((Read-Host 'Type SIGN HELD MADDONO V3 INTERNAL AAB to continue') -cne 'SIGN HELD MADDONO V3 INTERNAL AAB') {
    throw 'Cancelled. No signing output created.'
}
Assert-CleanSource
Assert-Original
Assert-UploadIdentity
# Exclusive directory creation; no -Force, no overwrite of any output.
New-Item -ItemType Directory -Path $out -ErrorAction Stop | Out-Null
try {
    Assert-PlainDirectory $out
    Write-Host 'Enter your existing keystore password at the native keytool prompt to export ONLY the public certificate.'
    & $keytool -exportcert -alias $alias -keystore $key -storetype PKCS12 -file $export
    if ($LASTEXITCODE -ne 0) { throw 'Public export refused.' }
    Assert-PlainFile $export 65536
    if ((Hash $export) -cne $certPin) { throw 'Keystore does not match the reviewed upload certificate.' }
    Assert-UploadIdentity
    Assert-CleanSource
    Assert-Original
    if (Test-Path -LiteralPath $pending) { throw 'Pending output exists.' }
    Write-Host 'Enter the SAME keystore password at the native jarsigner prompt. Never send it to chat.'
    & $jarsigner -keystore $key -storetype PKCS12 -sigfile MADDONO -sigalg SHA256withRSA -digestalg SHA-256 -signedjar $pending $bundle $alias
    if ($LASTEXITCODE -ne 0) { throw 'Native signing refused.' }
    Assert-PlainFile $pending 100MB
    Assert-UploadIdentity
    Assert-Original
    Assert-CleanSource
    # jarsigner has indicated signing, but acceptance depends on all 240
    # payload bytes and each cryptographic CodeSigner matching the pin.
    $proof = @(& $java $signedAudit $bundle $pending $cert)
    if ($LASTEXITCODE -ne 0) { throw 'Signed bundle audit refused.' }
    $signedDigest = Hash $pending
    $signedSize = (Get-Item -LiteralPath $pending).Length
    if ($proof.Count -ne 4 -or
        $proof[0] -cne 'SIGNED AAB: EXACT 240 PAYLOAD ENTRIES / 3 SIGNATURE ENTRIES / VERIFIED SINGLE UPLOAD SIGNER' -or
        $proof[1] -cne "UPLOAD_CERT_SHA256=$certPin" -or
        $proof[2] -cne "SIGNED_AAB_SHA256=$signedDigest" -or
        $proof[3] -cne "SIGNED_AAB_BYTES=$signedSize") {
        throw 'Signed output differs from independent audit proof.'
    }
    $proof | ForEach-Object { Write-Host $_ }
    if (Test-Path -LiteralPath $signed) { throw 'Final signed output exists.' }
    [IO.File]::Move($pending,$signed)
    Assert-PlainFile $signed 100MB
    if ((Hash $signed) -cne $signedDigest -or (Get-Item -LiteralPath $signed).Length -ne $signedSize) { throw 'Final signed copy readback differs.' }
    Assert-Original
    Assert-UploadIdentity
    Assert-CleanSource
    Write-Host "SIGNED_AAB_PATH=$signed"
    Write-Host "SIGNED_AAB_SHA256=$signedDigest"
    Write-Host "SIGNED_AAB_BYTES=$signedSize"
    Write-Host 'HELD MADDONO V3 INTERNAL SIGNED AAB READY / ORIGINAL UNCHANGED / PINNED UPLOAD SIGNER / NOT UPLOADED'
    Write-Host 'NO PLAY WRITE / NO CLOUD CHANGE / NO PUBLICATION / NO REAL ENTITLEMENT'
} catch {
    Write-Host 'STOP: Preserve original and all signing outputs. Do not retry blindly.'
    throw
}
