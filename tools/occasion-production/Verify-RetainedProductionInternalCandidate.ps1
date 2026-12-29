#Requires -Version 5.1
# Read-only audit of the already-built exact candidate. No Gradle, signing,
# keys, upload, cloud command, file extraction, or repair/replacement.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$bundle = Join-Path $repo 'platform\occasionProductionInternal\build\outputs\bundle\release\occasionProductionInternal-release.aab'
$source = Join-Path $PSScriptRoot 'HeldProductionInternalBundleAudit.java'
$pin = '63eb599f0d7ff63d9b0f736d3c52b28084df93f1182e84e2b0ab97645251af79'
$status = @(& git -C $repo status --porcelain)
if ($LASTEXITCODE -ne 0 -or $status.Count -ne 0) {
    throw 'STOP: Use the clean synchronized Occasions worktree.'
}
$head = @(& git -C $repo rev-parse HEAD)
if ($LASTEXITCODE -ne 0 -or $head.Count -ne 1 -or $head[0] -notmatch '^[0-9a-f]{40}$') {
    throw 'STOP: Cannot verify audit source commit.'
}
function Assert-Retained {
    $item = Get-Item -LiteralPath $bundle -Force
    if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $item.Length -ne 6710) {
        throw 'STOP: Retained AAB length or file type differs; preserve it.'
    }
    if ((Get-FileHash -LiteralPath $bundle -Algorithm SHA256).Hash.ToLowerInvariant() -cne $pin) {
        throw 'STOP: Retained AAB digest differs; preserve it.'
    }
}
Assert-Retained
$jdk = $env:JAVA_HOME
if (-not $jdk) { $jdk = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr' }
$java = Join-Path $jdk 'bin\java.exe'
if (-not (Test-Path -LiteralPath $java -PathType Leaf)) { throw 'STOP: Existing Android Studio JDK missing.' }
Write-Host "AUDIT_SOURCE_COMMIT=$($head[0])"
Write-Host 'RETAINED UNSIGNED CANDIDATE PRECHECK / EXACT SHA-256 / NO REBUILD'
& $java $source '--review-retained' $bundle
if ($LASTEXITCODE -ne 0) { throw 'STOP: Retained AAB audit refused; preserve the AAB and report output.' }
Assert-Retained
Write-Host 'RETAINED AAB UNCHANGED / NO BUILD / NO SIGNING / NO PLAY WRITE / NO CLOUD CHANGE'
