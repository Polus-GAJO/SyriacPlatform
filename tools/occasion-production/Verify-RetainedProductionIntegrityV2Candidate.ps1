#Requires -Version 5.1
# Read-only audit of the already-built exact candidate. No Gradle, signing,
# keys, upload, cloud command, file extraction, or repair/replacement.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$bundle = Join-Path $repo 'platform\occasionProductionIntegrityInternal\build\outputs\bundle\release\occasionProductionIntegrityInternal-release.aab'
$source = Join-Path $PSScriptRoot 'HeldProductionIntegrityV2BundleAudit.java'
$pin = '6018ecf97b41b5a957c6e2c82a274fb567b42f70cb915afdf23e0d547b114194'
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
    if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $item.Length -ne 582823) {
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
Write-Host 'RETAINED V2 UNSIGNED CANDIDATE PRECHECK / EXACT SHA-256 / NO REBUILD'
& $java $source '--unsigned' $bundle
if ($LASTEXITCODE -ne 0) { throw 'STOP: Retained AAB audit refused; preserve the AAB and report output.' }
Assert-Retained
Write-Host 'RETAINED AAB UNCHANGED / NO BUILD / NO SIGNING / NO PLAY WRITE / NO CLOUD CHANGE'
