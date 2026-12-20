#Requires -Version 5.1
# Local author-only candidate. No HTTP, credentials, APK install or publication.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][long]$OccasionId,
    [string]$ResumeRunId
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

if ($OccasionId -le 0) { throw 'OccasionId must be positive.' }
$root = Split-Path -Parent $PSScriptRoot
$platform = Join-Path $root 'platform'
$gradle = Join-Path $platform 'gradlew.bat'
if (-not (Test-Path -LiteralPath $gradle -PathType Leaf)) {
    throw "Required Gradle wrapper is missing: $gradle"
}
$resuming = $PSBoundParameters.ContainsKey('ResumeRunId')
if ($resuming) {
    if ($ResumeRunId -cnotmatch '^[0-9a-f]{32}$') { throw 'Invalid candidate run ID.' }
    $runId = $ResumeRunId
} else {
    $exports = Join-Path $root "author-database\exports\occasion-$OccasionId"
    $mediaExport = Join-Path $root 'author-database\exports\media'
    foreach ($required in @((Join-Path $exports 'OccaExis.csv'), (Join-Path $exports 'Occasion.csv'))) {
        if (-not (Test-Path -LiteralPath $required -PathType Leaf)) {
            throw "Required export file is missing: $required"
        }
    }
    if (-not (Test-Path -LiteralPath $mediaExport -PathType Container)) {
        throw "Shared media export is missing: $mediaExport"
    }
    $runId = [guid]::NewGuid().ToString('N')
}
# Resume only an explicitly selected built but not yet retained candidate.
# Never overwrite an existing candidate or change an existing preview.
$runRoot = Join-Path $root "buildtools\build\sandbox-candidates\$runId"
if ($resuming) {
    if (-not (Test-Path -LiteralPath (Join-Path $runRoot 'package\manifest.json') -PathType Leaf) -or
        (Test-Path -LiteralPath (Join-Path $runRoot 'validated'))) {
        throw 'Resume requires an existing built package and no validated directory. No files changed.'
    }
    Write-Host "R2 RESUMING LOCAL CANDIDATE: $runId"
}
$gradleArgs = @("-PsandboxCandidateId=$runId", "-PsandboxCandidateOccasion=$OccasionId", '--console=plain')
Write-Host "R2 LOCAL CANDIDATE RUN: $runId"
Push-Location $platform
try {
    if (-not $resuming) {
        & $gradle ':buildtools:buildOccasionSandboxCandidate' @gradleArgs
        if ($LASTEXITCODE -ne 0) { throw 'Fresh candidate build failed. No upload performed.' }
    }
    & $gradle ':shared:testAndroidHostTest' @gradleArgs
    if ($LASTEXITCODE -ne 0) { throw 'Candidate verification failed. No upload performed.' }
} finally {
    Pop-Location
}

# Only trust a retained output after successful host validation and an
# independent exact length and digest check on the file the author will upload.
$validated = Join-Path $runRoot 'validated'
$catalogPath = Join-Path $validated 'candidate-catalog.json'
if (-not (Test-Path -LiteralPath $catalogPath -PathType Leaf)) {
    throw 'Verified candidate catalog was not produced. Do not upload.'
}
$catalog = Get-Content -LiteralPath $catalogPath -Encoding UTF8 -Raw | ConvertFrom-Json
$entries = @($catalog.entries)
if ($catalog.channel -cne 'SANDBOX' -or $entries.Count -ne 1) {
    throw 'Unexpected candidate catalog. Do not upload.'
}
$entry = $entries[0]
if ($entry.revision.occasionId -ne $OccasionId -or
    $entry.revision.contentVersion -cnotmatch '^sha256:[0-9a-f]{64}$' -or
    $entry.artifact.archiveSha256 -cnotmatch '^sha256:[0-9a-f]{64}$') {
    throw 'Unexpected candidate identity. Do not upload.'
}
$hash = $entry.artifact.archiveSha256.Substring(7)
$key = "occasion-$OccasionId-$hash.zip"
$zip = Join-Path $validated $key
if (-not (Test-Path -LiteralPath $zip -PathType Leaf)) { throw 'Verified archive is missing.' }
$actualHash = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.ToLowerInvariant()
$actualSize = (Get-Item -LiteralPath $zip).Length
if ($actualHash -cne $hash -or $actualSize -ne $entry.artifact.downloadSizeBytes) {
    throw 'Retained archive length/hash does not match verification. Do not upload.'
}

Write-Host "R2 INDEPENDENT POWERSHELL SHA256 OK: $actualHash"
Write-Host "R2 CANDIDATE OBJECT KEY: $key"
Write-Host "R2 CANDIDATE ZIP: $zip"
Write-Host "R2 CANDIDATE CATALOG: $catalogPath"
Write-Host 'R2 CANDIDATE READY FOR AUTHOR REVIEW - NOT UPLOADED' -ForegroundColor Green
