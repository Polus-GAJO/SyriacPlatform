#Requires -Version 5.1
# Exact read-only review; neither rebuild nor sign. The successful attempt 2
# remains detached at its immutable build source. Do not sync it or move its AAB.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$candidate = Join-Path (Split-Path -Parent $repo) ((Split-Path -Leaf $repo) + '-v3-candidate-2')
$bundle = Join-Path $candidate 'platform\androidApp\build\outputs\bundle\release\androidApp-release.aab'
$source = Join-Path $PSScriptRoot 'HeldRealAppV3Audit.java'
$pin = '95e32d00d2316d80cbc488e9c5080d8a74c1d0e197c09a9145ff1e1c3d8932fa'
$bytes = 15025022
$buildCommit = '7b5fa176763446885bb984cd58efef7c030ff373'
$head = @(& git -C $candidate rev-parse HEAD)
if ($LASTEXITCODE -ne 0 -or $head.Count -ne 1 -or $head[0] -cne $buildCommit) {
    throw 'STOP: Retained candidate worktree source differs.'
}
foreach ($tree in @($repo,$candidate)) {
    $status = @(& git -C $tree status --porcelain --untracked-files=all)
    if ($LASTEXITCODE -ne 0 -or $status.Count -ne 0) { throw 'STOP: Worktree not clean; preserve both trees.' }
}
function Assert-Retained {
    $item = Get-Item -LiteralPath $bundle -Force
    if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $item.Length -ne $bytes -or
        (Get-FileHash -LiteralPath $bundle -Algorithm SHA256).Hash.ToLowerInvariant() -cne $pin) {
        throw 'STOP: Original AAB differs. Preserve it; do not rebuild.'
    }
}
Assert-Retained
$jdk = $env:JAVA_HOME
if (-not $jdk) { $jdk = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr' }
$java = Join-Path $jdk 'bin\java.exe'
if (-not (Test-Path -LiteralPath $java -PathType Leaf)) { throw 'STOP: Existing Android Studio JDK missing.' }
Write-Host "BUILD_SOURCE_COMMIT=$buildCommit"
Write-Host 'HELD REAL MADDONO V3 EXACT RETAINED AAB / BINARY REVIEW / NO REBUILD'
& $java $source $bundle
if ($LASTEXITCODE -ne 0) { throw 'STOP: Retained binary review refused. Preserve outputs.' }
Assert-Retained
Write-Host 'ORIGINAL UNCHANGED / NO SIGNING / NO PLAY WRITE / NO CLOUD CHANGE'
