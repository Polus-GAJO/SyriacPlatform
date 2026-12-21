#Requires -Version 5.1
# Only the isolated, offline entitlement diagnostic APK. No uninstall, clear,
# author files, Cloudflare credentials, store purchases or production state.
[CmdletBinding()]
param([ValidateSet('Initialize','Reopen')][string]$Phase = 'Initialize')
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$platform = Join-Path $root 'platform'
$sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$adb = Join-Path $sdk 'platform-tools\adb.exe'
$appId = 'org.syriacplatform.entitlementsandbox'
$activity = "$appId/$appId.EntitlementDeviceActivity"
$state = & $adb get-state
if ($LASTEXITCODE -ne 0 -or "$state".Trim() -ne 'device') {
    throw 'Connect exactly one authorized Android device.'
}
function Read-Trace {
    # The diagnostic activity writes fixed markers only. Startup may not
    # yet have created its trace; tolerate missing file while polling.
    $oldPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        $lines = @(& $adb shell run-as $appId cat no_backup/entitlement-device-status.txt 2>$null)
        if ($LASTEXITCODE -eq 0) { return ($lines -join [Environment]::NewLine) }
        return ''
    } finally { $ErrorActionPreference = $oldPreference }
}

if ($Phase -eq 'Initialize') {
    $gradle = Join-Path $platform 'gradlew.bat'
    $apk = Join-Path $platform 'build\entitlement-device-sandbox\entitlementSandbox\outputs\apk\debug\entitlementSandbox-debug.apk'
    $aapt = Get-ChildItem -LiteralPath (Join-Path $sdk 'build-tools') -Directory |
        Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName 'aapt2.exe' } |
        Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
    if (-not $aapt) { throw 'Android build-tools aapt2.exe is required.' }
    Push-Location $platform
    try {
        & $gradle ':entitlementSandbox:assembleDebug' '-PentitlementDeviceSandbox=true' '--no-build-cache' '--console=plain'
        if ($LASTEXITCODE -ne 0) { throw 'Diagnostic build failed. No APK installed.' }
    } finally { Pop-Location }
    if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) { throw 'Diagnostic APK missing.' }
    $badging = @(& $aapt dump badging $apk)
    if ($LASTEXITCODE -ne 0 -or -not ($badging -cmatch "^package: name='org\.syriacplatform\.entitlementsandbox' ") -or
        -not ($badging -cmatch '^application-debuggable$')) {
        throw 'APK is not the expected isolated debug diagnostic. No APK installed.'
    }
    $permissions = @(& $aapt dump permissions $apk)
    if ($LASTEXITCODE -ne 0 -or ($permissions -match 'android\.permission\.INTERNET|com\.android\.vending\.BILLING')) {
        throw 'Diagnostic APK has unexpected network/billing permission. No APK installed.'
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($apk)
    try {
        $unexpected = @($zip.Entries | Where-Object {
            $_.FullName -match '^assets/(occasion-library|remote-occasion-sandbox)/|/files/(manifest\.json$|content/|media/)'
        })
        if ($unexpected.Count -ne 0) { throw 'Unexpected author package assets. No APK installed.' }
    } finally { $zip.Dispose() }
    Write-Host "ENTITLEMENT DEVICE APK ID / DEBUG / NO NETWORK / NO BILLING / NO CONTENT VERIFIED"
    & $adb install -r $apk
    if ($LASTEXITCODE -ne 0) { throw 'Diagnostic APK installation failed.' }
    $runId = [Guid]::NewGuid().ToString('N')
    $phaseName = 'initialize'
} else {
    $previous = Read-Trace
    $match = [regex]::Match($previous, '(?m)^ENTITLEMENT DEVICE PASS phase=initialize run=([0-9a-f]{32})\r?$')
    if (-not $match.Success -or $previous -cnotmatch '(?m)^ENTITLEMENT DEVICE REAL RETENTION BOUNDED / OTHER SCOPES / IDENTITY OK\r?$') { throw 'First complete the current Initialize successfully. Reopen does not create or replace any key.' }
    $runId = $match.Groups[1].Value
    $phaseName = 'reopen'
}

# Stop ONLY this diagnostics process to force a genuinely fresh process.
& $adb shell am force-stop $appId
if ($LASTEXITCODE -ne 0) { throw 'Diagnostic force-stop failed.' }
& $adb shell am start -W -n $activity --es phase $phaseName --es runId $runId
if ($LASTEXITCODE -ne 0) { throw 'Diagnostic activity could not start.' }
$start = "ENTITLEMENT DEVICE START phase=$phaseName run=$runId"
$pass = "ENTITLEMENT DEVICE PASS phase=$phaseName run=$runId"
$fail = "ENTITLEMENT DEVICE FAIL phase=$phaseName run=$runId"
$requiredFenceMarkers = if ($phaseName -eq 'initialize') {
    @('ENTITLEMENT DEVICE REAL FENCE KEY / FRESH PROOF / SAME DECISION NO ROTATION OK',
      'ENTITLEMENT DEVICE REAL FENCE WHOLE FILE PAIR ROLLBACK REFUSED',
      'ENTITLEMENT DEVICE REAL FENCE BEFORE FIRST FILE FAILURE OK',
      'ENTITLEMENT DEVICE REAL FENCE MISSING / FRESH RECOVERY / RESTORE / KEY REQUIRED OK',
      'ENTITLEMENT DEVICE REAL FENCE DENIAL / SEPARATE SCOPE OK',
      'ENTITLEMENT DEVICE REAL RETENTION EXACT LOWER MARKER / OLD PAIR REFUSED',
      'ENTITLEMENT DEVICE REAL RETENTION INTERRUPTED PUBLICATION KEEPS BOTH',
      'ENTITLEMENT DEVICE REAL RETENTION OPTIONAL FAILURE / FRESH RETRY OK',
      'ENTITLEMENT DEVICE REAL RETENTION BOUNDED / OTHER SCOPES / IDENTITY OK')
} else {
    @('ENTITLEMENT DEVICE REOPEN REAL FENCE WHOLE FILE PAIR ROLLBACK REFUSED',
      'ENTITLEMENT DEVICE REOPEN REAL FENCE FIRST FILE FAILURE REFUSED',
      'ENTITLEMENT DEVICE REOPEN REAL FENCE RESTORED OWNED / OFFLINE KEY PROOF OK',
      'ENTITLEMENT DEVICE REOPEN REAL FENCE DENIAL / SEPARATE SCOPE OK',
      'ENTITLEMENT DEVICE REOPEN REAL RETENTION OLD PAIR REFUSED',
      'ENTITLEMENT DEVICE REOPEN REAL RETENTION INTERRUPTED PAIR REFUSED',
      'ENTITLEMENT DEVICE REOPEN REAL RETENTION OWNED / BOUNDED / OFFLINE PROOF OK')
}
for ($i = 0; $i -lt 180; $i++) {
    $trace = Read-Trace
    $lines = @($trace -split '\r?\n')
    if (($lines -ccontains $start) -and (($lines -ccontains $pass) -or ($lines -ccontains $fail))) {
        $lines | Where-Object { $_ -cmatch '^ENTITLEMENT DEVICE [A-Z0-9 /=-]+(?: phase=(?:initialize|reopen) run=[0-9a-f]{32})?$' }
        if ($lines -ccontains $fail) { throw 'Entitlement device diagnostic refused. See safe markers above.' }
        foreach ($required in $requiredFenceMarkers) {
            if ($lines -cnotcontains $required) { throw 'Current independent checkpoint marker missing.' }
        }
        Write-Host 'ENTITLEMENT DEVICE PHASE COMPLETE'
        return
    }
    Start-Sleep -Seconds 1
}
throw 'Diagnostic did not complete in time. Read the safe entitlement-device-status.txt trace before retrying.'
