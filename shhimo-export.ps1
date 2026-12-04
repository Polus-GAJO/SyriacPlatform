
# Export a new Shhimo beta APK for external testing.
# Daily preview builds do not increment the version.
# Run after exporting the latest Book 1 data from Access.

param(
    [string]$ReleaseRoot = "D:\ShhimoReleases"
)

$ErrorActionPreference = "Stop"

$root = $PSScriptRoot
$platform = Join-Path $root "platform"
$preview = Join-Path $root "shhimo-preview.ps1"
$gradle = Join-Path $platform "gradlew.bat"
$config = Join-Path $platform "shhimoApp\build.gradle.kts"
$apk = Join-Path $platform "shhimoApp\build\outputs\apk\debug\shhimoApp-debug.apk"
$metadata = Join-Path (Split-Path $apk -Parent) "output-metadata.json"

# APK signing configuration.

$expectedCertificate = "2b983f9ae746954c8d2aa3fda2556f3466025206f990eeee7403f8aaee4ffdba"

$buildTools = Join-Path $env:LOCALAPPDATA `
    "Android\Sdk\build-tools"

$apksigner = Get-ChildItem -LiteralPath $buildTools `
    -Directory |
    Where-Object {
        $_.Name -match '^\d+\.\d+\.\d+$' -and
        (Test-Path (Join-Path $_.FullName "apksigner.bat"))
    } |
    Sort-Object { [version]$_.Name } -Descending |
    Select-Object -First 1 |
    ForEach-Object {
        Join-Path $_.FullName "apksigner.bat"
    }

if (-not $apksigner) {
    throw "Android apksigner was not found."
}

function Get-ApkCertificate {
    param(
        [Parameter(Mandatory = $true)]
        [string]$ApkPath
    )

    if (-not (Test-Path -LiteralPath $ApkPath -PathType Leaf)) {
        throw "APK not found: $ApkPath"
    }

    $result = & $apksigner verify --verbose --print-certs $ApkPath
    $exitCode = $LASTEXITCODE

    if ($exitCode -ne 0) {
        throw "APK signature verification failed: $ApkPath"
    }

    $resultText = $result -join "`n"

    if ($resultText -notmatch '(?m)^Number of signers:\s*1\s*$') {
        throw "Expected exactly one APK signer."
    }

    $certMatches = [regex]::Matches(
        $resultText,
        '(?im)certificate SHA-256 digest:[ \t]*([a-f0-9]{64})\b'
    )

    $certificates = @(
        $certMatches |
        ForEach-Object {
            $_.Groups[1].Value.ToLowerInvariant()
        } |
        Sort-Object -Unique
    )

    if ($certificates.Count -ne 1) {
        throw "Cannot identify a unique APK signing certificate."
    }

    return $certificates[0]
}

# Check required files.

foreach ($file in @($preview, $gradle, $config)) {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) {
        throw "Required file not found: $file"
    }
}

# Read current version.

$originalBytes = [System.IO.File]::ReadAllBytes($config)
$originalConfig = Get-Content -LiteralPath $config -Raw

$codePattern = '(?m)^([ \t]*versionCode[ \t]*=[ \t]*)(\d+)([ \t]*\r?)$'
$namePattern = '(?m)^([ \t]*versionName[ \t]*=[ \t]*")(\d+\.\d+\.\d+)-beta\.(\d+)("[ \t]*\r?)$'

$codeMatches = [regex]::Matches($originalConfig, $codePattern)
$nameMatches = [regex]::Matches($originalConfig, $namePattern)

if ($codeMatches.Count -ne 1 -or $nameMatches.Count -ne 1) {
    throw "Cannot identify a unique Shhimo beta version."
}

$currentCode = [int]$codeMatches[0].Groups[2].Value
$baseVersion = $nameMatches[0].Groups[2].Value
$currentBeta = [int]$nameMatches[0].Groups[3].Value

$currentVersion = "$baseVersion-beta.$currentBeta"

$newCode = $currentCode + 1
$newBeta = $currentBeta + 1
$newVersion = "$baseVersion-beta.$newBeta"

$releaseDir = Join-Path $ReleaseRoot $newVersion
$apkName = "Shhimo-$newVersion.apk"

# Locate the previously distributed APK.

$previousApkName = "Shhimo-$currentVersion.apk"

$previousCandidates = @(
    (Join-Path $ReleaseRoot $previousApkName)
    (Join-Path (Join-Path $ReleaseRoot $currentVersion) $previousApkName)
)

$previousApk = $previousCandidates |
    Where-Object {
        Test-Path -LiteralPath $_ -PathType Leaf
    } |
    Select-Object -First 1

if (-not $previousApk) {
    throw "Previous release APK not found: $currentVersion"
}

# Never overwrite an existing release.

if ((Test-Path -LiteralPath $releaseDir) -or
    (Test-Path -LiteralPath (Join-Path $ReleaseRoot $apkName))) {
    throw "Release $newVersion already exists."
}

Write-Host ""
Write-Host "SHHIMO BETA EXPORT" -ForegroundColor Cyan
Write-Host "------------------"
Write-Host "Current version : $currentVersion ($currentCode)"
Write-Host "New version     : $newVersion ($newCode)"
Write-Host "Destination     : $releaseDir"
Write-Host ""
Write-Host "Make sure the latest Access export is complete."

$confirm = Read-Host "Create this beta release? (Y/N)"

if ($confirm -notmatch '^[Yy]$') {
    Write-Host "Export cancelled. Version unchanged."
    return
}

Write-Host "Verifying previous release signature..." `
    -ForegroundColor Cyan

$previousCertificate = Get-ApkCertificate `
    -ApkPath $previousApk

if ($previousCertificate -ne $expectedCertificate) {
    throw "Previous release certificate does not match the trusted certificate."
}

Write-Host "Previous release signature verified." `
    -ForegroundColor Green

# Prepare temporary release directory.

New-Item -ItemType Directory -Path $ReleaseRoot -Force |
    Out-Null

$staging = Join-Path $ReleaseRoot (
    ".shhimo-export-" + [guid]::NewGuid().ToString("N")
)

$completed = $false
$configChanged = $false

try {
    New-Item -ItemType Directory -Path $staging |
        Out-Null

    # Step 1: Refresh the package without installing.

    Write-Host ""
    Write-Host "[1/5] Building latest Shhimo package..." `
        -ForegroundColor Cyan

    & $preview -BuildOnly

    # Step 2: Update version.

    Write-Host "[2/5] Updating version..." `
        -ForegroundColor Cyan

    $updatedConfig = [regex]::Replace(
        $originalConfig,
        $codePattern,
        { param($m)
            $m.Groups[1].Value +
            $newCode +
            $m.Groups[3].Value
        }
    )

    $updatedConfig = [regex]::Replace(
        $updatedConfig,
        $namePattern,
        { param($m)
            $m.Groups[1].Value +
            $newVersion +
            $m.Groups[4].Value
        }
    )

    $configChanged = $true

    [System.IO.File]::WriteAllText(
        $config,
        $updatedConfig,
        [System.Text.UTF8Encoding]::new($false)
    )

    # Step 3: Build APK without installing.

    Write-Host "[3/5] Building beta APK..." `
        -ForegroundColor Cyan

    Push-Location $platform

    try {
        & $gradle :shhimoApp:assembleDebug

        if ($LASTEXITCODE -ne 0) {
            throw "Shhimo APK build failed."
        }
    }
    finally {
        Pop-Location
    }

    # Step 4: Verify Gradle output metadata.

    Write-Host "[4/5] Verifying APK version..." `
        -ForegroundColor Cyan

    if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) {
        throw "APK was not generated."
    }

    if (-not (Test-Path -LiteralPath $metadata -PathType Leaf)) {
        throw "APK output metadata was not found."
    }

    $meta = Get-Content -LiteralPath $metadata -Raw |
        ConvertFrom-Json

    $entry = @($meta.elements | Where-Object {
        $_.outputFile -eq "shhimoApp-debug.apk"
    })

    if ($entry.Count -ne 1) {
        throw "Cannot identify the generated APK."
    }

    if ($entry[0].versionCode -ne $newCode -or
        $entry[0].versionName -ne $newVersion) {
        throw "Generated APK version does not match."
    }

    if ($meta.applicationId -ne "org.syriacplatform.shhimo") {
        throw "Unexpected application ID."
    }

# Verify the new APK signing certificate.

Write-Host "Verifying new APK signature..." `
    -ForegroundColor Cyan

$newCertificate = Get-ApkCertificate -ApkPath $apk

if ($newCertificate -ne $expectedCertificate -or
    $newCertificate -ne $previousCertificate) {

    throw "APK signing certificate mismatch. Release rejected."
}

Write-Host "APK signing certificate verified." `
    -ForegroundColor Green

    # Step 5: Archive APK and release information.

    Write-Host "[5/5] Archiving beta release..." `
        -ForegroundColor Cyan

    $exportedApk = Join-Path $staging $apkName

    Copy-Item -LiteralPath $apk -Destination $exportedApk

    $hash = Get-FileHash -LiteralPath $exportedApk `
        -Algorithm SHA256

    $sizeMB = [math]::Round(
        (Get-Item -LiteralPath $exportedApk).Length / 1MB,
        2
    )

    "$($hash.Hash)  $apkName" |
        Set-Content (Join-Path $staging "SHA256.txt") `
            -Encoding ASCII

    Push-Location $root

    try {
        $branch = git branch --show-current
        if ($LASTEXITCODE -ne 0) {
            throw "Cannot read Git branch."
        }

        $commit = git rev-parse HEAD
        if ($LASTEXITCODE -ne 0) {
            throw "Cannot read Git commit."
        }

        $gitStatus = git status --short
        if ($LASTEXITCODE -ne 0) {
            throw "Cannot read Git status."
        }
    }
    finally {
        Pop-Location
    }

    @(
        "SHHIMO BETA RELEASE"
        "==================="
        ""
        "Version Name: $newVersion"
        "Version Code: $newCode"
        "Application ID: org.syriacplatform.shhimo"
        "Build Type: Debug"
        "Export Date: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss zzz')"
        "APK: $apkName"
        "APK Size MB: $sizeMB"
        "SHA256: $($hash.Hash)"
	"Signing Certificate SHA256: $newCertificate"
	"Previous Release: $currentVersion"
	"Signature Verification: PASSED"
        ""
        "Git Branch: $branch"
        "Git Base Commit: $commit"
        ""
        "Git working tree at export:"
        $gitStatus
    ) | Set-Content `
        (Join-Path $staging "release-info.txt") `
        -Encoding UTF8

    $manifest = Join-Path $platform `
        "shhimoApp\src\debug\assets\shhimo\manifest.json"

    Copy-Item -LiteralPath $manifest `
        -Destination (Join-Path $staging "package-manifest.json")

    if (Test-Path -LiteralPath $releaseDir) {
        throw "Release destination already exists."
    }

    Move-Item -LiteralPath $staging -Destination $releaseDir

    $completed = $true
}
finally {
    if (-not $completed) {
        if ($configChanged) {
            [System.IO.File]::WriteAllBytes(
                $config,
                $originalBytes
            )

            Write-Warning "Previous version restored."
        }

        if (Test-Path -LiteralPath $staging) {
            Remove-Item -LiteralPath $staging -Recurse -Force
        }
    }
}

Write-Host ""
Write-Host "SHHIMO BETA EXPORT SUCCESSFUL" `
    -ForegroundColor Green

Write-Host "Version : $newVersion"
Write-Host "Code    : $newCode"
Write-Host "Size MB : $sizeMB"
Write-Host "APK     : $(Join-Path $releaseDir $apkName)"
Write-Host "SHA256  : $($hash.Hash)"
Write-Host ""
Write-Host "No device installation was performed."
Write-Host "No Git commit or push was performed."
