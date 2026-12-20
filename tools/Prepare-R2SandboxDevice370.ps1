#Requires -Version 5.1
# Builds/installs only the separately identified R2 debug sandbox, never the regular app.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$platform = Join-Path $root 'platform'
$gradle = Join-Path $platform 'gradlew.bat'
$sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$adb = Join-Path $sdk 'platform-tools\adb.exe'
$apk = Join-Path $platform 'build\r2-device-sandbox\androidApp\outputs\apk\debug\androidApp-debug.apk'
$appId = 'org.syriacplatform.r2sandbox'
$anchor = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'R2SandboxOccasion370.json') -Encoding UTF8 -Raw | ConvertFrom-Json
if ($anchor.occasionId -ne 370 -or $anchor.candidateRunId -cnotmatch '^[0-9a-f]{32}$') {
    throw 'Unexpected approved sandbox candidate.'
}
$catalogPath = Join-Path $root "buildtools\build\sandbox-candidates\$($anchor.candidateRunId)\validated\candidate-catalog.json"
if ($anchor.objectKey -cnotmatch '^occasion-370-[0-9a-f]{64}\.zip$') { throw 'Unexpected approved object key.' }
$archivePath = Join-Path (Split-Path -Parent $catalogPath) $anchor.objectKey
foreach ($required in @($gradle, $adb, $catalogPath, $archivePath)) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) { throw "Required local file missing: $required" }
}
$catalog = Get-Content -LiteralPath $catalogPath -Encoding UTF8 -Raw | ConvertFrom-Json
$entries = @($catalog.entries)
if ($catalog.channel -cne 'SANDBOX' -or $entries.Count -ne 1 -or
    $entries[0].revision.occasionId -ne $anchor.occasionId -or
    $entries[0].revision.contentVersion -cne $anchor.contentVersion -or
    $entries[0].artifact.archiveSha256 -cne $anchor.archiveSha256 -or
    $entries[0].artifact.downloadSizeBytes -ne $anchor.downloadSizeBytes -or
    $entries[0].artifact.installedSizeBytes -ne $anchor.installedSizeBytes) {
    throw 'Local metadata differs from the approved candidate.'
}

# Check the Android connection and APK identity tool before building.
$state = & $adb get-state
if ($LASTEXITCODE -ne 0 -or "$state".Trim() -ne 'device') { throw 'Connect exactly one authorized Android device.' }
$aapt = Get-ChildItem -LiteralPath (Join-Path $sdk 'build-tools') -Directory |
    Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName 'aapt2.exe' } |
    Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
if (-not $aapt) { throw 'Android build-tools aapt2.exe is required to check APK identity.' }

Push-Location $platform
try {
    & $gradle ':shared:testAndroidHostTest' '-PremoteCatalogContractTest=true' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'Remote contract/HTTPS target tests failed. No APK installed.' }
    & $gradle ':androidApp:assembleDebug' '-PremoteSandboxDevicePreview=true' "-PremoteSandboxCandidateRunId=$($anchor.candidateRunId)" '--no-build-cache' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'R2 sandbox debug build failed. No APK installed.' }
} finally {
    Pop-Location
}
if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) { throw 'Sandbox APK missing.' }

# Critical gate: never install the normal app under this workflow.
$badging = (& $aapt dump badging $apk) -join "`n"
if ($LASTEXITCODE -ne 0 -or $badging -notmatch "(?m)^package: name='org\.syriacplatform\.r2sandbox'\s") {
    throw 'APK identity is not the separate R2 sandbox. No APK installed.'
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($apk)
try {
    $names = @($zip.Entries | ForEach-Object { $_.FullName })
    foreach ($file in @('catalog.json','anchor.json','signature.der','public.der')) {
        if ($names -cnotcontains "assets/remote-occasion-sandbox/$file") { throw 'Required sandbox catalog asset missing.' }
    }
    $bundled = @($names | Where-Object {
        $_ -like 'assets/occasion-library/*' -or $_ -like '*/files/manifest.json' -or
        $_ -like '*/files/content/*' -or $_ -like '*/files/media/*'
    })
    if ($bundled.Count -ne 0) {
        Write-Host "Unexpected bundled asset count: $($bundled.Count)"
        $bundled | Select-Object -First 15 | ForEach-Object { Write-Host $_ }
        throw 'A bundled Occasion package was unexpectedly included. No APK installed.'
    }
} finally { $zip.Dispose() }
Write-Host "R2 DEVICE APK ID VERIFIED: $appId; no bundled occasion package"
& $adb install -r $apk
if ($LASTEXITCODE -ne 0) { throw 'Separate sandbox APK installation failed. Do not uninstall or clear data.' }
& $adb shell am start -n "$appId/org.syriacplatform.RemoteSandboxActivity"
if ($LASTEXITCODE -ne 0) { throw 'Unable to start the separate sandbox app.' }
Write-Host 'R2 DEVICE SANDBOX APK READY - REGULAR APP UNCHANGED' -ForegroundColor Green
