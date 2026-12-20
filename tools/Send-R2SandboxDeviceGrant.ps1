#Requires -Version 5.1
# Sends only a short-lived, single-object grant to the separate R2 debug app.
# No R2 access/secret credential is sent to Android, Gradle, Git or command arguments.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Endpoint,
    [switch]$TamperSignature
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'R2SandboxSigV4.ps1')
Assert-R2SandboxSigV4SelfTest
if ($Endpoint -cnotmatch '^https://[a-f0-9]{32}\.r2\.cloudflarestorage\.com/?$') {
    throw 'Use the HTTPS account S3 API endpoint, without a bucket or query.'
}
$appId = 'org.syriacplatform.r2sandbox'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$anchor = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'R2SandboxOccasion370.json') -Encoding UTF8 -Raw | ConvertFrom-Json
if ($anchor.occasionId -ne 370 -or $anchor.archiveSha256 -cnotmatch '^sha256:[0-9a-f]{64}$' -or
    $anchor.objectKey -cne "occasion-370-$($anchor.archiveSha256.Substring(7)).zip") { throw 'Unexpected approved object.' }
if (-not (Test-Path -LiteralPath $adb -PathType Leaf)) { throw 'adb not found.' }
$state = & $adb get-state
if ($LASTEXITCODE -ne 0 -or "$state".Trim() -ne 'device') { throw 'Connect exactly one authorized Android device.' }
& $adb shell run-as $appId id | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Install the separate debug sandbox first.' }
# Force-stop only the test app. Its durable records and the regular app are untouched.
& $adb shell am force-stop $appId
if ($LASTEXITCODE -ne 0) { throw 'Unable to stop the isolated test app.' }
& $adb shell "run-as $appId sh -c 'test ! -e no_backup/r2-sandbox-grant.pending'"
if ($LASTEXITCODE -ne 0) { throw 'A prior grant is pending. Start the sandbox app to consume it; no overwrite performed.' }

$accessSecure = $secretSecure = $access = $secret = $grant = $null
$phase = 'LOCAL CREDENTIAL INPUT'
try {
    $accessSecure = Read-Host 'R2 Access Key ID (hidden)' -AsSecureString
    $secretSecure = Read-Host 'R2 Secret Access Key (hidden)' -AsSecureString
    $access = [System.Net.NetworkCredential]::new('', $accessSecure).Password.Trim()
    $secret = [System.Net.NetworkCredential]::new('', $secretSecure).Password.Trim()
    if ($access -cnotmatch '^[A-Za-z0-9]{32}$' -or $secret -cnotmatch '^[A-Za-z0-9]{64}$') {
        throw 'Unexpected R2 S3 credential format.'
    }
    $phase = 'GENERATE ONE-OBJECT GRANT'
    $hostName = ([Uri]$Endpoint).Host
    $grant = New-SignedGetUri $hostName "/syriacplatform-sandbox/$($anchor.objectKey)" 'auto' $access $secret ([DateTime]::UtcNow) 300
    $access = $secret = $null
    $accessSecure.Dispose(); $accessSecure = $null
    $secretSecure.Dispose(); $secretSecure = $null
    if ($TamperSignature) {
        $last = $grant.Substring($grant.Length - 1)
        $changed = if ($last -ceq '0') { '1' } else { '0' }
        $grant = $grant.Substring(0, $grant.Length - 1) + $changed
        Write-Host 'R2 DEVICE INTENTIONAL TAMPER TEST'
    }

    $phase = 'PRIVATE ADB STDIN HANDOFF'
    # -T disables terminal echo. The URL is stdin, not a process argument,
    # and the exact no-backup file is new (shell noclobber). The app unlinks
    # this test-owned file on launch; the UI starts a transfer only after selection.
    $handoff = "run-as $appId sh -c 'umask 077; mkdir -p no_backup && set -C && cat > no_backup/r2-sandbox-grant.pending'"
    $grant | & $adb shell -T $handoff | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Private handoff failed.' }
    $grant = $null
    Write-Host 'R2 DEVICE ONE-TIME GRANT HANDED OFF'
} catch {
    throw "R2 DEVICE GRANT FAILED at $phase. No signed URL or raw diagnostic printed."
} finally {
    $access = $secret = $grant = $null
    if ($null -ne $accessSecure) { $accessSecure.Dispose() }
    if ($null -ne $secretSecure) { $secretSecure.Dispose() }
}
& $adb shell am start -n "$appId/org.syriacplatform.RemoteSandboxActivity"
if ($LASTEXITCODE -ne 0) { throw 'Sandbox app did not start; launch it promptly to consume the grant.' }
Write-Host 'R2 DEVICE SANDBOX STARTED - open Manage library and select Download within 5 minutes'
Write-Host 'Inspect only safe sandbox markers:'
Write-Host '& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell run-as org.syriacplatform.r2sandbox cat no_backup/r2-sandbox-status.txt'
Write-Host 'Wait for R2 DEVICE SANDBOX TRACE FINISHED at startup; after explicit selection wait for R2 DEVICE USER ACTION FINISHED.'
