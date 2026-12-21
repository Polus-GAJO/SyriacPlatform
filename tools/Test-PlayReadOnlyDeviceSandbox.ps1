#Requires -Version 5.1
# Real SDK read-only fixture. No Play Console changes, account/product setup,
# uninstall, clear-data, purchase flow, entitlement, R2 or ordinary app action.
[CmdletBinding()]
param([ValidateSet('Online','Offline','Recovery')][string]$Phase = 'Online')
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$platform = Join-Path $root 'platform'
$sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$adb = Join-Path $sdk 'platform-tools\adb.exe'
$appId = 'org.syriacplatform.commerce.fixture'
$activity = "$appId/$appId.PlayReadOnlyDeviceActivity"
$phaseName = $Phase.ToLowerInvariant()
$state = & $adb get-state
if ($LASTEXITCODE -ne 0 -or "$state".Trim() -ne 'device') {
    throw 'Connect exactly one authorized Android device by USB.'
}

# Operator declares phase; do not change device networking or assert offline.
$gradle = Join-Path $platform 'gradlew.bat'
$apk = Join-Path $platform 'build\play-read-only-device\playReadOnlySandbox\outputs\apk\debug\playReadOnlySandbox-debug.apk'
$aapt = Get-ChildItem -LiteralPath (Join-Path $sdk 'build-tools') -Directory |
    Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName 'aapt2.exe' } |
    Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
if (-not $aapt) { throw 'Android build-tools aapt2.exe is required.' }

Push-Location $platform
try {
    & $gradle ':playReadOnlySandbox:assembleDebug' '-PplayBillingReadOnlyDevice=true' '--no-build-cache' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'Play diagnostic build failed. No APK installed.' }
} finally { Pop-Location }
if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) { throw 'Diagnostic APK missing.' }
$badging = @(& $aapt dump badging $apk)
if ($LASTEXITCODE -ne 0 -or -not ($badging -cmatch "^package: name='org\.syriacplatform\.commerce\.fixture' ") -or
    -not ($badging -cmatch '^application-debuggable$')) {
    throw 'APK is not the expected isolated debug Play diagnostic. No APK installed.'
}
$permissions = @(& $aapt dump permissions $apk)
if ($LASTEXITCODE -ne 0 -or ($permissions -match 'android\.permission\.INTERNET') -or
    -not ($permissions -cmatch "com\.android\.vending\.BILLING")) {
    throw 'Diagnostic APK has unexpected network or missing billing permission. No APK installed.'
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($apk)
try {
    $unexpected = @($zip.Entries | Where-Object {
        $_.FullName -match '^assets/(occasion-library|remote-occasion-sandbox)/|/files/(manifest\.json$|content/|media/)'
    })
    if ($unexpected.Count -ne 0) { throw 'Unexpected author package assets. No APK installed.' }
} finally { $zip.Dispose() }
Write-Host 'PLAY DEVICE APK ID / DEBUG / BILLING DECLARED / NO DIRECT INTERNET / NO CONTENT VERIFIED'

# Only the reserved fixture package. No uninstall or clear, and Android
# enforces signing compatibility if a fixture is already present.
& $adb install -r $apk
if ($LASTEXITCODE -ne 0) { throw 'Play diagnostic APK installation failed.' }
$runId = [Guid]::NewGuid().ToString('N')
& $adb shell am force-stop $appId
if ($LASTEXITCODE -ne 0) { throw 'Play diagnostic force-stop failed.' }
& $adb shell am start -W -n $activity --es phase $phaseName --es runId $runId
if ($LASTEXITCODE -ne 0) { throw 'Play diagnostic activity could not start.' }

function Read-Trace {
    # Read only the diagnostic's own no-backup file. Do not display raw
    # logcat, SDK debug strings, exceptions, tokens, account or purchase data.
    $oldPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        $lines = @(& $adb shell run-as $appId cat no_backup/play-read-only-device-status.txt 2>$null)
        if ($LASTEXITCODE -eq 0) { return ($lines -join [Environment]::NewLine) }
        return ''
    } finally { $ErrorActionPreference = $oldPreference }
}
$start = "PLAY DEVICE START phase=$phaseName run=$runId"
$complete = "PLAY DEVICE COMPLETE phase=$phaseName run=$runId"
$fail = "PLAY DEVICE FAIL phase=$phaseName run=$runId"
$aborted = "PLAY DEVICE ABORTED phase=$phaseName run=$runId"
$codes = 'OK|USER_CANCELED|ITEM_ALREADY_OWNED|ITEM_UNAVAILABLE|SERVICE_DISCONNECTED|SERVICE_UNAVAILABLE|BILLING_UNAVAILABLE|NETWORK_ERROR|OTHER_ERROR'
$outcomes = 'SUBMISSION_REFUSED|CONNECTION_RETIRED|BOUNDED_TIMEOUT|INVENTORY_OBSERVED|INVENTORY_INDETERMINATE'
$safeMarkers = @(
    '^PLAY DEVICE FIXTURE DEBUG / NO BACKUP / BILLING DECLARED / NO DIRECT INTERNET OK$',
    '^PLAY DEVICE ATTEMPT [12] (BEGIN|READY|EXPLICIT_REFRESH|CONNECT_RETURNED|CONNECT_FAILED|INVENTORY_RETURNED|INVENTORY_FAILED|SERVICE_DISCONNECTED|CLOSE_RETURNED|CLOSE_FAILED|LOCAL_OWNER_TERMINAL)$',
    "^PLAY DEVICE ATTEMPT [12] (SETUP_REPLY|INVENTORY_REPLY) ($codes)$",
    '^PLAY DEVICE ATTEMPT [12] TIMEOUT (CONNECT|INITIAL|REFRESH)$',
    '^PLAY DEVICE ATTEMPT [12] (INITIAL|REFRESH) (NO_MATCHING_FIXTURE_ITEM|PENDING_UNVERIFIED|PURCHASE_CANDIDATE_UNVERIFIED|INDETERMINATE)$',
    "^PLAY DEVICE ATTEMPT [12] OUTCOME ($outcomes)$",
    '^PLAY DEVICE READ ONLY / NO PURCHASE / NO ENTITLEMENT$',
    '^PLAY DEVICE (TRACE_FAILURE|DIAGNOSTIC_FAILURE|CLOSE_OR_TRACE_FAILURE)$'
)
for ($i = 0; $i -lt 150; $i++) {
    $trace = Read-Trace
    if ($trace.Length -gt 32768) { throw 'Diagnostic trace exceeds safe bound.' }
    $lines = @($trace -split '\r?\n')
    if (($lines -ccontains $start) -and (($lines -ccontains $complete) -or
        ($lines -ccontains $fail) -or ($lines -ccontains $aborted))) {
        if (($lines | Where-Object { $_ -ceq $start } | Measure-Object).Count -ne 1) {
            throw 'Unexpected trace start markers.'
        }
        $lines | Where-Object {
            $line = $_
            ($line -ceq $start) -or ($line -ceq $complete) -or ($line -ceq $fail) -or ($line -ceq $aborted) -or
                @($safeMarkers | Where-Object { $line -cmatch $_ }).Count -gt 0
        }
        if ($lines -ccontains $fail -or $lines -ccontains $aborted) {
            throw 'Play diagnostic failed or left foreground; no live-store acceptance.'
        }
        if ($lines -cnotcontains 'PLAY DEVICE FIXTURE DEBUG / NO BACKUP / BILLING DECLARED / NO DIRECT INTERNET OK' -or
            $lines -cnotcontains 'PLAY DEVICE READ ONLY / NO PURCHASE / NO ENTITLEMENT') {
            throw 'Required isolation marker missing.'
        }
        foreach ($attempt in 1,2) {
            if ($lines -cnotcontains "PLAY DEVICE ATTEMPT $attempt BEGIN" -or
                $lines -cnotcontains "PLAY DEVICE ATTEMPT $attempt LOCAL_OWNER_TERMINAL" -or
                @($lines -cmatch "^PLAY DEVICE ATTEMPT $attempt OUTCOME ($outcomes)$").Count -ne 1 -or
                $lines -ccontains "PLAY DEVICE ATTEMPT $attempt CLOSE_FAILED" -or
                ($lines -cnotcontains "PLAY DEVICE ATTEMPT $attempt CLOSE_RETURNED" -and
                 $lines -cnotcontains "PLAY DEVICE ATTEMPT $attempt CONNECT_FAILED")) {
                throw 'Required bounded attempt/closure markers missing.'
            }
        }
        if ($lines -cmatch '^PLAY DEVICE ATTEMPT [12] OUTCOME INVENTORY_OBSERVED$') {
            Write-Host 'PLAY DEVICE USABLE CLIENT INVENTORY OBSERVED / NOT OWNERSHIP'
        } else {
            Write-Host 'PLAY DEVICE NO USABLE CLIENT INVENTORY / REFUSAL OR TIMEOUT NOT LIVE ACCEPTANCE'
        }
        Write-Host 'PLAY DEVICE READ ONLY DIAGNOSTIC COMPLETE'
        return
    }
    Start-Sleep -Seconds 1
}
throw 'Play read-only diagnostic did not complete in time. No store success inferred.'
