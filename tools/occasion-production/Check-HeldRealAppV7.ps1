# Verify actual native compilation and host tests; no install, signing or upload.
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$status = @(& git -C $repo status --porcelain --untracked-files=all)
if ($LASTEXITCODE -ne 0 -or $status.Count -ne 0) { throw 'STOP: Source worktree is not clean.' }
$head = @(& git -C $repo rev-parse HEAD)
if ($LASTEXITCODE -ne 0 -or $head.Count -ne 1 -or $head[0] -cnotmatch '^[0-9a-f]{40}$') { throw 'STOP: Source identity unavailable.' }
if (-not $env:ANDROID_HOME) {
    if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT }
    else { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
}
if (-not (Test-Path -LiteralPath (Join-Path $env:ANDROID_HOME 'platforms\android-36\android.jar') -PathType Leaf)) {
    throw 'STOP: Android SDK 36 missing. Review existing SDK path.'
}
if ($env:ANDROID_SDK_ROOT -and
    ([IO.Path]::GetFullPath($env:ANDROID_HOME).TrimEnd('\') -ine [IO.Path]::GetFullPath($env:ANDROID_SDK_ROOT).TrimEnd('\'))) {
    throw 'STOP: Android SDK environment paths disagree.'
}
if (-not $env:JAVA_HOME) {
    $studioJdk = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (-not (Test-Path -LiteralPath (Join-Path $studioJdk 'bin\java.exe') -PathType Leaf)) { throw 'STOP: JAVA_HOME missing.' }
    $env:JAVA_HOME = $studioJdk
}
if (-not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe') -PathType Leaf)) { throw 'STOP: JDK missing.' }
Write-Host "SOURCE_COMMIT=$($head[0])"
Push-Location (Join-Path $repo 'platform')
try {
    Write-Host 'MADDONO V7 NATIVE CHECK / HOST TESTS AND RELEASE KOTLIN ONLY'
    & .\gradlew.bat ':shared:testAndroidHostTest' '-PremoteCatalogContractTest=true' '-PoccasionProductionPaidLibraryHostTest=true' '--no-daemon' '--no-configuration-cache'
    if ($LASTEXITCODE -ne 0) { throw 'STOP: V7 Android host tests failed.' }
    & .\gradlew.bat ':androidApp:compileReleaseKotlin' '-PoccasionProductionCompileCheck=true' '-PoccasionProductionFreeLibraryCompileCheck=true' '-PoccasionProductionPaidLibraryCompileCheck=true' '--no-daemon' '--no-configuration-cache'
    if ($LASTEXITCODE -ne 0) { throw 'STOP: V7 release Kotlin compile failed.' }
    Write-Host 'MADDONO V7 NATIVE TESTS AND RELEASE KOTLIN VERIFIED / NO APK AAB SIGNING OR CLOUD CHANGE'
} finally {
    Pop-Location
}
