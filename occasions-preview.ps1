# Author-only, multi-Occasion live-content preview.
# First export the changed Occasion CSVs (and shared media CSVs) from Access.
# This APK reads the prepared packages directly, not the durable installed library.
# Neither the durable registry nor the app's private installed packages are reset.
param(
    [Parameter(Mandatory = $true)]
    [long[]]$OccasionIds,
    [long[]]$RefreshIds,
    [string]$KeystorePath = "D:\SyriacPlatformSigning\shhimo-beta.keystore",
    [switch]$BuildOnly
)

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$platform = Join-Path $root "platform"
$gradle = Join-Path $platform "gradlew.bat"
$generated = Join-Path $root "buildtools\build\generated"
$exports = Join-Path $root "author-database\exports"
$apk = Join-Path $platform "androidApp\build\outputs\apk\debug\androidApp-debug.apk"
$backupRoot = Join-Path (Split-Path -Parent $root) (
    "SyriacPlatformLocalBackups\OccasionPreview\preview-" +
    (Get-Date -Format "yyyyMMdd-HHmmss") + "-" + [guid]::NewGuid().ToString("N")
)

if ($OccasionIds.Count -lt 2 -or
    @($OccasionIds | Where-Object { $_ -le 0 }).Count -ne 0 -or
    @($OccasionIds | Sort-Object -Unique).Count -ne $OccasionIds.Count) {
    throw "Specify at least two distinct positive Occasion IDs, in display order."
}
if (-not $PSBoundParameters.ContainsKey("RefreshIds")) {
    $RefreshIds = $OccasionIds
}
if (@($RefreshIds | Where-Object { $_ -le 0 -or $_ -notin $OccasionIds }).Count -ne 0 -or
    @($RefreshIds | Sort-Object -Unique).Count -ne $RefreshIds.Count) {
    throw "RefreshIds must be distinct IDs from OccasionIds."
}
foreach ($required in @($gradle, $KeystorePath)) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) {
        throw "Required file not found: $required"
    }
}
if (-not $BuildOnly) {
    $adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (-not (Test-Path -LiteralPath $adb -PathType Leaf)) {
        throw "Android adb not found: $adb"
    }
}

function Assert-PreparedPackage([string]$directory) {
    $manifestPath = Join-Path $directory "manifest.json"
    $occasionsPath = Join-Path $directory "content\occasions.json"
    if (-not (Test-Path -LiteralPath $manifestPath -PathType Leaf) -or
        -not (Test-Path -LiteralPath $occasionsPath -PathType Leaf)) {
        throw "Prepared package missing or incomplete: $directory"
    }
    $manifest = Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
    if ($manifest.contentVersion -cnotmatch '^sha256:[0-9a-f]{64}$') {
        throw "Prepared package has no current SHA-256 revision: $directory"
    }
    Write-Host "$directory : $($manifest.contentVersion)"
}

# Check prerequisites for the full catalog before moving any existing package.
foreach ($id in $OccasionIds) {
    if ($id -in $RefreshIds) {
        $source = Join-Path $exports "occasion-$id"
        if (-not (Test-Path -LiteralPath (Join-Path $source "OccaExis.csv") -PathType Leaf) -or
            -not (Test-Path -LiteralPath (Join-Path $source "Occasion.csv") -PathType Leaf)) {
            throw "Export Occasion $id from Access first: $source"
        }
    } else {
        Assert-PreparedPackage (Join-Path $generated "occasion-$id-preview")
    }
}

Write-Host "AUTHOR PREVIEW: newest bundled content, not durable library management." -ForegroundColor Cyan
Push-Location $platform
try {
    foreach ($id in $RefreshIds) {
        $name = "occasion-$id-preview"
        $directory = Join-Path $generated $name
        $backup = $null
        if (Test-Path -LiteralPath $directory) {
            New-Item -ItemType Directory -Path $backupRoot -Force | Out-Null
            $backup = Join-Path $backupRoot $name
            Move-Item -LiteralPath $directory -Destination $backup
        }
        try {
            & $gradle :buildtools:buildOccasionPreview "-PoccasionId=$id" --console=plain
            if ($LASTEXITCODE -ne 0) { throw "Build of Occasion $id failed." }
            Assert-PreparedPackage $directory
        } catch {
            # Preserve a partial new package for diagnosis, then restore the previous one.
            if (Test-Path -LiteralPath $directory) {
                New-Item -ItemType Directory -Path $backupRoot -Force | Out-Null
                Move-Item -LiteralPath $directory -Destination (Join-Path $backupRoot "$name-failed")
            }
            if ($backup) {
                Move-Item -LiteralPath $backup -Destination $directory
            }
            throw
        }
    }

    foreach ($id in $OccasionIds) {
        Assert-PreparedPackage (Join-Path $generated "occasion-$id-preview")
    }

    $ids = $OccasionIds -join ","
    # Deliberately omit libraryDurablePreview and libraryManagementPreview.
    & $gradle :androidApp:assembleDebug "-PlibraryPreviewOccasionIds=$ids" "-PoccasionsDebugKeystore=$KeystorePath" --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Author library APK build failed." }
    if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) { throw "APK not found: $apk" }
    if (-not $BuildOnly) {
        & $adb install -r $apk
        if ($LASTEXITCODE -ne 0) { throw "APK update failed. Do not uninstall or clear app data." }
    }
} finally {
    Pop-Location
}

Write-Host "OCCASIONS AUTHOR PREVIEW SUCCESSFUL" -ForegroundColor Green
Write-Host "APK: $apk"
if (Test-Path -LiteralPath $backupRoot) {
    Write-Host "Previous generated packages preserved at: $backupRoot"
}
Write-Host "No version change, Git commit, or durable library deletion was performed."
