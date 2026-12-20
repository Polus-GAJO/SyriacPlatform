#Requires -Version 5.1
# Author-only temporary Worker operator token; never send R2 keys to the phone.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][SecureString]$OperatorToken,
    [switch]$WrongToken
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$appId = 'org.syriacplatform.r2sandbox'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (-not (Test-Path -LiteralPath $adb -PathType Leaf)) { throw 'adb not found.' }
$state = & $adb get-state
if ($LASTEXITCODE -ne 0 -or "$state".Trim() -ne 'device') { throw 'Connect exactly one authorized Android device.' }
& $adb shell run-as $appId id | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Install the updated separate debug sandbox first.' }

$token = $null
$phase = 'OPERATOR TOKEN VALIDATION'
try {
    $token = [System.Net.NetworkCredential]::new('', $OperatorToken).Password
    if ($token -cnotmatch '^[0-9a-f]{64}$') { throw 'Unexpected operator token format.' }
    if ($WrongToken) {
        $first = if ($token.Substring(0,1) -ceq '0') { '1' } else { '0' }
        $token = $first + $token.Substring(1)
        Write-Host 'R2 DEVICE INTENTIONAL WRONG WORKER TOKEN TEST'
    }
    $phase = 'ISOLATED APP STOP / PENDING FILE CHECK'
    & $adb shell am force-stop $appId
    if ($LASTEXITCODE -ne 0) { throw 'Unable to stop isolated app.' }
    & $adb shell "run-as $appId sh -c 'test ! -e no_backup/r2-sandbox-grant.pending && test ! -L no_backup/r2-sandbox-grant.pending && test ! -e no_backup/r2-sandbox-operator.pending && test ! -L no_backup/r2-sandbox-operator.pending'"
    if ($LASTEXITCODE -ne 0) { throw 'Pending handoff exists; no overwrite performed.' }
    $phase = 'PRIVATE ADB STDIN HANDOFF'
    $handoff = "run-as $appId sh -c 'umask 077; mkdir -p no_backup && set -C && cat > no_backup/r2-sandbox-operator.pending'"
    $token | & $adb shell -T $handoff | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Private handoff failed.' }
    $token = $null
    Write-Host 'R2 DEVICE WORKER OPERATOR TOKEN HANDED OFF'
} catch {
    throw "R2 DEVICE WORKER TOKEN FAILED at $phase. No token or raw diagnostic printed."
} finally {
    $token = $null
}
& $adb shell am start -n "$appId/org.syriacplatform.RemoteSandboxActivity"
if ($LASTEXITCODE -ne 0) { throw 'Sandbox did not start; launch it to consume the pending handoff.' }
Write-Host 'R2 DEVICE WORKER SANDBOX STARTED - open Manage library and select Download'
Write-Host 'Inspect only safe sandbox markers:'
Write-Host '& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell run-as org.syriacplatform.r2sandbox cat no_backup/r2-sandbox-status.txt'
Write-Host 'Wait for R2 DEVICE SANDBOX TRACE FINISHED at startup; after explicit selection wait for R2 DEVICE USER ACTION FINISHED.'
