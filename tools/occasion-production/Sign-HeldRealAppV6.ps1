#Requires -Version 5.1
# One explicit local signing action; only the reviewed retained unsigned AAB.
# No Gradle, upload, cloud, publishing, or entitlement operation.
[CmdletBinding()]
param([ValidateRange(1,10)][int]$Attempt = 1)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$candidateName = (Split-Path -Leaf $repo) + '-v6-candidate'
if ($Attempt -gt 1) { $candidateName += "-$Attempt" }
$candidate = Join-Path (Split-Path -Parent $repo) $candidateName
$build = Join-Path $candidate 'platform\androidApp\build'
$bundle = Join-Path $build 'outputs\bundle\release\androidApp-release.aab'
$out = Join-Path $build 'held-signed-v6'
$pending = Join-Path $out 'pending-upload-signed.aab'
$signed = Join-Path $out 'Maddono-v6-upload-signed.aab'
$export = Join-Path $out 'keystore-public.cer'
$audit = Join-Path $PSScriptRoot 'HeldRealAppV6Audit.java'
$baseline = Join-Path (Split-Path -Parent $repo) ((Split-Path -Leaf $repo) + '-v5-candidate')
$v5 = Join-Path $baseline 'platform\androidApp\build\outputs\bundle\release\androidApp-release.aab'
$signedAudit = Join-Path $PSScriptRoot 'HeldRealAppV5SignedAudit.java'
$receipt = Join-Path $build 'held-v6-review.json'
$stagedImage = Join-Path $build 'held-v5-ui-assets\shhimo-parchment.jpg'
$certPin = '99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd'
$alias = 'occasionsproductionupload'
$acceptedAudit = 'cce2c346ef7f114427e0b8b1e47c43a4bfff0fb7'
# Signing independently repeats the exact V5-to-V6 binary review.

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
    if ($LASTEXITCODE -ne 0 -or $built.Count -ne 1 -or $built[0] -cne $head) {
        throw 'STOP: Retained V6 build source differs.'
    }
    $status = @(& git -C $candidate status --porcelain --untracked-files=all)
    if ($LASTEXITCODE -ne 0 -or $status.Count -ne 0) { throw 'STOP: Retained V6 candidate source is not clean.' }
    Assert-PlainFile $receipt 16384
    Assert-PlainFile $stagedImage 404122
    if ((Hash $receipt) -cne $receiptHash -or (Hash $stagedImage) -cne $parchmentSha -or
        (Get-Item -LiteralPath $stagedImage).Length -ne 404122) {
        throw 'STOP: Retained receipt or parchment differs.'
    }
    Assert-PlainFile $bundle 100MB
    if ((Get-Item -LiteralPath $bundle).Length -ne $unsignedBytes -or (Hash $bundle) -cne $unsignedPin) {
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
Assert-PlainDirectory (Split-Path -Parent $stagedImage)
Assert-PlainFile $receipt 16384
$receiptHash = Hash $receipt
$review = Get-Content -LiteralPath $receipt -Raw -Encoding UTF8 | ConvertFrom-Json
if (@($review.PSObject.Properties.Name).Count -ne 5 -or $review.sourceCommit -cne $head -or
    $review.unsignedSha256 -cnotmatch '^[a-f0-9]{64}$' -or
    $review.inventorySha256 -cnotmatch '^[a-f0-9]{64}$' -or
    $review.parchmentSha256 -cne 'a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7a503b070a56d4dd89' -or
    $review.unsignedBytes -le 0 -or $review.unsignedBytes -gt 100MB) {
    throw 'STOP: Retained V6 receipt refused.'
}
$unsignedPin = [string]$review.unsignedSha256
$unsignedBytes = [long]$review.unsignedBytes
$payloadPin = [string]$review.inventorySha256
$parchmentSha = [string]$review.parchmentSha256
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

# Independently repeat the exact retained V6 binary review against V5.
Assert-PlainFile $v5 15437275
$proof = @(& $java $audit $bundle $unsignedPin ([string]$unsignedBytes) $v5 $parchmentSha)
if ($LASTEXITCODE -ne 0 -or $proof -cnotcontains 'V6 BASELINE MATCH / BILLING PERMISSION ONLY MANIFEST POLICY CHANGE / SAME DEPENDENCIES, NATIVE, RESOURCES AND ASSETS' -or
    $proof -cnotcontains "RETAINED_PAYLOAD_INVENTORY_SHA256=$payloadPin") {
    $proof | ForEach-Object { Write-Host $_ }
    throw 'STOP: Retained V6 baseline review refused. Preserve all artifacts.'
}
Write-Host 'V6 BASELINE MATCH / BILLING PERMISSION ONLY MANIFEST POLICY CHANGE / SAME DEPENDENCIES, NATIVE, RESOURCES AND ASSETS'
Write-Host "RETAINED_PAYLOAD_INVENTORY_SHA256=$payloadPin"
Assert-CleanSource
Assert-Original
Write-Host "SIGN_SOURCE_COMMIT=$head"
Write-Host 'HELD MADDONO V6 SIGNING PRECHECK / EXACT UNSIGNED AAB / PINNED PUBLIC UPLOAD CERTIFICATE'
Write-Host 'Create only a new local signed copy of version 6. Original remains unsigned. No Play or cloud access. No concurrent build or key operation.'
if ((Read-Host 'Type SIGN HELD MADDONO V6 INTERNAL AAB to continue') -cne 'SIGN HELD MADDONO V6 INTERNAL AAB') {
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
    # jarsigner has indicated signing, but acceptance depends on all
    # payload bytes and each cryptographic CodeSigner matching the pin.
    $proof = @(& $java $signedAudit $bundle $pending $cert $unsignedPin ([string]$unsignedBytes) $payloadPin)
    if ($LASTEXITCODE -ne 0) { throw 'Signed bundle audit refused.' }
    $signedDigest = Hash $pending
    $signedSize = (Get-Item -LiteralPath $pending).Length
    if ($proof.Count -ne 4 -or
        $proof[0] -cnotmatch '^SIGNED AAB: EXACT 24[0-3] PAYLOAD ENTRIES / 3 SIGNATURE ENTRIES / VERIFIED SINGLE UPLOAD SIGNER$' -or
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
    Write-Host 'HELD MADDONO V6 INTERNAL SIGNED AAB READY / ORIGINAL UNCHANGED / PINNED UPLOAD SIGNER / NOT UPLOADED'
    Write-Host 'NO PLAY WRITE / NO CLOUD CHANGE / NO PUBLICATION / NO NEW ENTITLEMENT'
} catch {
    Write-Host 'STOP: Preserve original and all signing outputs. Do not retry blindly.'
    throw
}
