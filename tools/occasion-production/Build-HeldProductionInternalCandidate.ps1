#Requires -Version 5.1
# This builds only an unsigned, local, content-free candidate. Never accesses
# the upload key, changes Play/Cloud or invokes the ordinary app packaging.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$platform = Join-Path $repo 'platform'
$project = Join-Path $platform 'occasionProductionInternal'
$gradle = Join-Path $platform 'gradlew.bat'
$build = Join-Path $project 'build'
$audit = Join-Path $PSScriptRoot 'HeldProductionInternalBundleAudit.java'

function Assert-CleanSource {
    $status = @(& git -C $repo status --porcelain)
    if ($LASTEXITCODE -ne 0 -or $status.Count -ne 0) {
        throw 'Use only a clean synchronized isolated Occasions worktree.'
    }
}
Assert-CleanSource
$head = @(& git -C $repo rev-parse HEAD)
if ($LASTEXITCODE -ne 0 -or $head.Count -ne 1 -or $head[0] -notmatch '^[0-9a-f]{40}$') {
    throw 'Cannot verify the local source commit.'
}
if ((Test-Path -LiteralPath $build) -or (Test-Path -LiteralPath (Join-Path $project 'local.properties'))) {
    throw 'Existing isolated build or local project settings; preserve them, do not retry blindly.'
}
# Same SDK/JDK as the existing workstation; select a local default only if
# unset, in this child PowerShell process only. No system policy or env change.
if (-not $env:ANDROID_HOME) {
    if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT }
    else { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
}
if (-not (Test-Path -LiteralPath (Join-Path $env:ANDROID_HOME 'platforms\android-36\android.jar') -PathType Leaf)) {
    throw 'Android SDK 36 not found in ANDROID_HOME; review the existing SDK path.'
}
if ($env:ANDROID_SDK_ROOT -and
    ([IO.Path]::GetFullPath($env:ANDROID_HOME).TrimEnd('\') -ine
     [IO.Path]::GetFullPath($env:ANDROID_SDK_ROOT).TrimEnd('\'))) {
    throw 'ANDROID_HOME and ANDROID_SDK_ROOT disagree; review the existing SDK path.'
}
if (-not $env:JAVA_HOME) {
    $studioJdk = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (Test-Path -LiteralPath (Join-Path $studioJdk 'bin\java.exe') -PathType Leaf) {
        $env:JAVA_HOME = $studioJdk
    } else { throw 'Set JAVA_HOME to the existing Android Studio JDK before review.' }
}
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
if (-not (Test-Path -LiteralPath $java -PathType Leaf)) { throw 'JDK missing.' }

Write-Host "SOURCE_COMMIT=$($head[0])"
Write-Host 'HELD MADDONO INTERNAL CANDIDATE PRECHECK / org.syriacplatform / VERSION 1 / UNSIGNED ONLY'
Write-Host 'No signing, upload, author content, payment or production runtime. No concurrent build.'
if ((Read-Host 'Type BUILD HELD MADDONO INTERNAL CANDIDATE to continue') -cne 'BUILD HELD MADDONO INTERNAL CANDIDATE') {
    throw 'Cancelled. No build started.'
}
Assert-CleanSource
# Use a fresh owned directory; retain every existing build or failed output.
New-Item -ItemType Directory -Path $build -ErrorAction Stop | Out-Null
& $gradle -p $project ':bundleRelease' '-PoccasionProductionInternalCandidate=held-v1' --no-configuration-cache --no-build-cache --rerun-tasks --no-daemon
if ($LASTEXITCODE -ne 0) { throw 'STOP: Build refused. Preserve the isolated build directory and report the error.' }
$folder = Join-Path $build 'outputs\bundle\release'
$bundles = @(Get-ChildItem -LiteralPath $folder -File -Filter '*.aab')
if ($bundles.Count -ne 1 -or $bundles[0].Name -cne 'occasionProductionInternal-release.aab') {
    throw 'STOP: Unexpected isolated AAB inventory. Preserve it.'
}
Assert-CleanSource
$current = @(& git -C $repo rev-parse HEAD)
if ($LASTEXITCODE -ne 0 -or $current.Count -ne 1 -or $current[0] -cne $head[0]) {
    throw 'STOP: Source commit changed during build. Preserve outputs.'
}
& $java $audit $bundles[0].FullName
if ($LASTEXITCODE -ne 0) { throw 'STOP: AAB audit refused. Preserve outputs.' }
Write-Host 'NO SIGNING / NO PLAY WRITE / NO CLOUD CHANGE / NO PUBLICATION / NO REAL ENTITLEMENT'
