#Requires -Version 5.1
# Author-only local preparation. No app installation, cloud connection or publication.
[CmdletBinding(DefaultParameterSetName = 'Build')]
param(
    [Parameter(Mandatory = $true, ParameterSetName = 'Build')][string]$SourceRoot,
    [Parameter(ParameterSetName = 'Build')][string]$MediaLibraryRoot,
    [Parameter(Mandatory = $true, ParameterSetName = 'Resume')][string]$ResumeRunId,
    [switch]$PrepareCatalogReview,
    [switch]$PrepareSigningRequest
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$resuming = $PSCmdlet.ParameterSetName -eq 'Resume'
if ($resuming) {
    if ($ResumeRunId -cnotmatch '^[0-9a-f]{32}$') { throw 'Invalid publication draft run ID.' }
    $runId = $ResumeRunId
} else {
    $source = Get-Item -LiteralPath $SourceRoot
    if (-not $source.PSIsContainer -or ($source.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw 'Expected the ordinary author-source checkout directory.'
    }
    if ([string]::Equals($source.FullName, (Get-Item -LiteralPath $root).FullName, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'Use the isolated Occasions worktree with the separate author-source path.'
    }
    $exports = Join-Path $source.FullName 'author-database\exports'
    foreach ($id in @(370,379)) {
        $dir = Join-Path $exports "occasion-$id"
        foreach ($name in @('Occasion.csv','OccaExis.csv')) {
            if (-not (Test-Path -LiteralPath (Join-Path $dir $name) -PathType Leaf)) {
                throw "Missing $name for OccN $id. Export it first; no APK or upload."
            }
        }
    }
    if (-not (Test-Path -LiteralPath (Join-Path $exports 'media') -PathType Container)) {
        throw 'Shared media export is missing.'
    }
    $runId = [guid]::NewGuid().ToString('N')
}
$plan = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'OccasionPublicationDraftPlan.json') -Encoding UTF8 -Raw | ConvertFrom-Json
if ($plan.kind -cne 'LOCAL_PUBLICATION_PLAN_ONLY' -or @($plan.occasions).Count -ne 2) {
    throw 'Unexpected local publication plan.'
}
foreach ($id in @(370,379)) {
    $selection = @($plan.occasions | Where-Object { $_.occasionId -eq $id })
    if ($selection.Count -ne 1 -or @('FREE','PAID') -cnotcontains $selection[0].proposedAccess) {
        throw "Invalid local access proposal for OccN $id."
    }
}
$platform = Join-Path $root 'platform'
$gradle = Join-Path $platform 'gradlew.bat'
$runRoot = Join-Path $root "buildtools\build\publication-drafts\$runId"
$commonArgs = @("-PpublicationDraftRunId=$runId", '--console=plain')
if ($resuming) {
    if (-not (Test-Path -LiteralPath $runRoot -PathType Container) -or
        (Test-Path -LiteralPath (Join-Path $runRoot 'verified'))) {
        throw 'Resume requires an existing local run with no verified output directory.'
    }
    foreach ($id in @(370,379)) {
        $package = Join-Path $runRoot "occasion-$id\package"
        if (-not (Test-Path -LiteralPath (Join-Path $package 'manifest.json') -PathType Leaf)) {
            throw "Resume requires an existing built package for OccN $id."
        }
    }
    Write-Host "RESUMING LOCAL PUBLICATION ARCHIVE VERIFICATION: $runId"
} else {
    $buildArgs = @("-PpublicationDraftSourceRoot=$($source.FullName)")
    if ($PSBoundParameters.ContainsKey('MediaLibraryRoot')) {
        $media = Get-Item -LiteralPath $MediaLibraryRoot
        if (-not $media.PSIsContainer) { throw 'MediaLibraryRoot must be a directory.' }
        $buildArgs += "-PmediaLibraryRoot=$($media.FullName)"
    }
    Write-Host "LOCAL PUBLICATION DRAFT RUN: $runId"
}
Push-Location $platform
try {
    if (-not $resuming) {
        & $gradle ':buildtools:buildOccasionPublicationDrafts' @commonArgs @buildArgs
        if ($LASTEXITCODE -ne 0) { throw 'Draft build failed; no publish.' }
    }
    & $gradle ':shared:testAndroidHostTest' @commonArgs
    if ($LASTEXITCODE -ne 0) { throw 'Archive verification failed; do not publish.' }
} finally { Pop-Location }

$verified = Join-Path $runRoot 'verified'
$reportPath = Join-Path $verified 'draft-artifacts.json'
$report = Get-Content -LiteralPath $reportPath -Encoding UTF8 -Raw | ConvertFrom-Json
if ($report.kind -cne 'LOCAL_PUBLICATION_REVIEW_ONLY' -or $report.runId -cne $runId -or @($report.archives).Count -ne 2) {
    throw 'Unexpected draft artifact report.'
}
$verifiedHashes = @{}
foreach ($id in @(370,379)) {
    $matchesForId = @($report.archives | Where-Object { $_.occasionId -eq $id })
    if ($matchesForId.Count -ne 1) { throw "Missing unique archive for OccN $id." }
    $entry = $matchesForId[0]
    if ($entry.proposedPackageId -cne "org.syriacplatform.occasion$id" -or
        $entry.archiveSha256 -cnotmatch '^sha256:[0-9a-f]{64}$' -or
        $entry.contentVersion -cnotmatch '^sha256:[0-9a-f]{64}$' -or
        $entry.mediaFileCount -le 0) {
        throw "Unexpected draft identity or media status for OccN $id."
    }
    $hash = $entry.archiveSha256.Substring(7)
    $archiveName = "occasion-$id-$hash.zip"
    if ($entry.archiveFile -cne $archiveName) { throw 'Unexpected archive filename.' }
    $archive = Join-Path $verified $archiveName
    if ((Get-Item -LiteralPath $archive).Length -ne $entry.downloadSizeBytes -or
        (Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash.ToLowerInvariant() -cne $hash) {
        throw "Independent archive verification failed for OccN $id."
    }
    $verifiedHashes[$id] = $hash
    $proposed = ($plan.occasions | Where-Object { $_.occasionId -eq $id }).proposedAccess
    Write-Host "DRAFT OccN=$id proposedAccess=$proposed archiveBytes=$($entry.downloadSizeBytes) mediaFiles=$($entry.mediaFileCount) SHA256=$hash"
}
Write-Host "DRAFT ARTIFACT REPORT: $reportPath"
Write-Host 'TWO LOCAL DRAFT ARCHIVES VERIFIED / NO UPLOAD / NO APP INSTALL / NO PURCHASE'

if ($PrepareCatalogReview -or $PrepareSigningRequest) {
    $node = Get-Command node -CommandType Application -ErrorAction Stop
    & $node.Source (Join-Path $PSScriptRoot 'prepare-occasion-catalog-draft.mjs') '--local-verified-run' $runId $verifiedHashes[370] $verifiedHashes[379]
    if ($LASTEXITCODE -ne 0) { throw 'Local unsigned catalog review failed. Verified archives retained; no publish.' }
    if ($PrepareSigningRequest) {
        & $node.Source (Join-Path $PSScriptRoot 'sign-occasion-production-catalog.mjs') '--prepare' $runId $verifiedHashes[370] $verifiedHashes[379]
        if ($LASTEXITCODE -ne 0) { throw 'Local signing request failed. Verified archives and unsigned review retained; no signing or publish.' }
    }
}

