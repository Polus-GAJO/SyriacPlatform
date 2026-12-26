#Requires -Version 5.1
# Separate actual-reader integration debug APK. No author data, network, purchases, signing
# credentials, production app install/uninstall or state clearing.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$platform = Join-Path $root 'platform'
$sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$adb = Join-Path $sdk 'platform-tools\adb.exe'
$appId = 'org.syriacplatform.commerceintegration'
$activity = "$appId/org.syriacplatform.CommerceReaderIntegrationActivity"
$state = & $adb get-state
if ($LASTEXITCODE -ne 0 -or "$state".Trim() -ne 'device') {
    throw 'Connect exactly one authorized Android device.'
}
$aapt = Get-ChildItem -LiteralPath (Join-Path $sdk 'build-tools') -Directory |
    Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName 'aapt2.exe' } |
    Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
if (-not $aapt) { throw 'Android build-tools aapt2.exe is required.' }
$gradle = Join-Path $platform 'gradlew.bat'
$apk = Join-Path $platform 'build\commerce-reader-integration\androidApp\outputs\apk\debug\androidApp-debug.apk'
Push-Location $platform
try {
    & $gradle ':androidApp:assembleDebug' '-PoccasionCommerceReaderIntegration=true' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'Offline commerce build failed. No APK installed.' }
} finally { Pop-Location }
if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) { throw 'Offline APK missing.' }
$badging = @(& $aapt dump badging $apk)
if ($LASTEXITCODE -ne 0 -or -not ($badging -cmatch "^package: name='org\.syriacplatform\.commerceintegration' ") -or
    -not ($badging -cmatch '^application-debuggable$') -or
    -not ($badging -cmatch "launchable-activity: name='org\.syriacplatform\.CommerceReaderIntegrationActivity'")) {
    throw 'APK identity or launcher check failed. No APK installed.'
}
$permissions = @(& $aapt dump permissions $apk)
if ($LASTEXITCODE -ne 0 -or ($permissions -match 'android\.permission\.INTERNET|com\.android\.vending\.BILLING')) {
    throw 'Offline APK has unexpected network or billing permission. No APK installed.'
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($apk)
try {
    $unexpected = @($zip.Entries | Where-Object {
        $_.FullName -match '^assets/(occasion-library|remote-occasion-sandbox|commerce-network|entitlement-sandbox)/|/files/(manifest\.json$|content/|media/)'
    })
    if ($unexpected.Count -ne 0) { throw 'Unexpected authored package assets. No APK installed.' }
    $expected = @('assets/commerce-offline/catalog.json', 'assets/commerce-offline/publisher-spki.hex',
        'assets/commerce-offline/catalog-signature.hex', 'assets/commerce-offline/free-archive.base64')
    $actual = @($zip.Entries | Where-Object { $_.FullName.StartsWith('assets/commerce-offline/') -and $_.Name } |
        ForEach-Object { $_.FullName })
    if (@(Compare-Object ($expected | Sort-Object) ($actual | Sort-Object) -CaseSensitive).Count -ne 0) {
        throw 'Unexpected offline fixture inventory. No APK installed.'
    }
    foreach ($asset in $expected) {
        $relative = $asset.Substring(7)
        $source = Join-Path (Join-Path $platform 'commerceOfflineSandbox\src\main\assets') $relative
        if (-not (Test-Path -LiteralPath $source -PathType Leaf)) { throw 'Reviewed fixture asset missing.' }
        $entry = $zip.GetEntry($asset)
        $hash = [Security.Cryptography.SHA256]::Create()
        try {
            $stream = $entry.Open()
            try { $actualHash = [BitConverter]::ToString($hash.ComputeHash($stream)).Replace('-','') }
            finally { $stream.Dispose() }
        } finally { $hash.Dispose() }
        if ($actualHash -cne (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash) {
            throw 'Packaged fixture differs from reviewed asset. No APK installed.'
        }
    }
} finally { $zip.Dispose() }
Write-Host 'REAL READER INTEGRATION APK ID / DEBUG / NO NETWORK / NO BILLING / SYNTHETIC CONTENT VERIFIED'
& $adb install -r $apk
if ($LASTEXITCODE -ne 0) { throw 'Offline fixture installation failed.' }
& $adb shell am force-stop $appId
if ($LASTEXITCODE -ne 0) { throw 'Could not stop offline fixture process.' }
& $adb shell am start -n $activity
if ($LASTEXITCODE -ne 0) { throw 'Offline fixture launcher failed.' }
Write-Host 'READER INTEGRATION INSTALLED AND STARTED / NORMAL APPS UNCHANGED'
Write-Host 'Initialize only on first use. Use Manage library. Download Free test rite, close library, open its prayer. Paid must remain locked.'
