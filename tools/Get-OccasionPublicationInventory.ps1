#Requires -Version 5.1
# Read-only inventory of local author exports; no Gradle or network requests.
[CmdletBinding()]
param([Parameter(Mandatory = $true)][string]$SourceRoot)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Assert-PlainDirectory([string]$Path) {
    $dir = Get-Item -LiteralPath $Path
    if (-not $dir.PSIsContainer -or ($dir.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw 'Expected an ordinary source directory (not a junction or symlink).'
    }
    return $dir
}

$root = Assert-PlainDirectory $SourceRoot
$author = Assert-PlainDirectory (Join-Path $root.FullName 'author-database')
$exports = Assert-PlainDirectory (Join-Path $author.FullName 'exports')
$required = @('Occasion.csv','Prayers.csv','OccaExis.csv','ExistsIn.csv',
    'ExistsInText.csv','PetExis.csv','Qolos.csv','Texts.csv','Petgomo.csv','Melody.csv','Qinto.csv')
$translations = @('Languages.csv','Translations.csv','TranslationLinks.csv')

function Test-PlainFile([string]$Path) {
    $entry = Get-Item -LiteralPath $Path -ErrorAction SilentlyContinue
    return ($null -ne $entry -and -not $entry.PSIsContainer -and
        -not ($entry.Attributes -band [IO.FileAttributes]::ReparsePoint))
}

$results = @(foreach ($directory in (Get-ChildItem -LiteralPath $exports.FullName -Directory)) {
    if (-not ($directory.Name -cmatch '^occasion-([1-9][0-9]*)
    $id = 0L
    if (-not [long]::TryParse($Matches[1], [ref]$id)) { continue }
    if ($directory.Attributes -band [IO.FileAttributes]::ReparsePoint) {
        Write-Warning "OccN $id skipped: junction or symlink."
        continue
    }
    $missing = @($required | Where-Object { -not (Test-PlainFile (Join-Path $directory.FullName $_)) })
    $translationsPresent = @($translations | Where-Object { Test-PlainFile (Join-Path $directory.FullName $_) })
    $title = ''
    $identityOk = $false
    if (Test-PlainFile (Join-Path $directory.FullName 'Occasion.csv')) {
        try {
            $rows = @(Import-Csv -LiteralPath (Join-Path $directory.FullName 'Occasion.csv') -Encoding UTF8)
            if ($rows.Count -eq 1 -and $null -ne $rows[0].PSObject.Properties['OccN'] -and
                $null -ne $rows[0].PSObject.Properties['Occasion']) {
                $rowId = 0L
                $identityOk = [long]::TryParse([string]$rows[0].OccN, [ref]$rowId) -and $rowId -eq $id
                if ($identityOk) { $title = ([string]$rows[0].Occasion).Trim() }
            }
        } catch {
            Write-Warning "OccN $id identity CSV could not be read."
        }
    }
    $status = 'SOURCE_FILES_PRESENT'
    if (-not $identityOk -or [string]::IsNullOrWhiteSpace($title)) { $status = 'IDENTITY_REVIEW_REQUIRED' }
    elseif ($missing.Count -ne 0) { $status = 'REQUIRED_FILES_MISSING' }
    elseif ($translationsPresent.Count -ne 0 -and $translationsPresent.Count -ne $translations.Count) {
        $status = 'TRANSLATION_EXPORT_INCOMPLETE'
    }
    [pscustomobject]@{
        OccN = $id
        Title = $title
        ExportStatus = $status
        MissingCsv = ($missing -join ', ')
    }
})

if ($results.Count -eq 0) { Write-Warning 'No occasion exports found.' }
else { $results | Sort-Object OccN | Format-List }
$media = Get-Item -LiteralPath (Join-Path $exports.FullName 'media') -ErrorAction SilentlyContinue
$mediaPresent = ($null -ne $media -and $media.PSIsContainer -and
    -not ($media.Attributes -band [IO.FileAttributes]::ReparsePoint))
Write-Host "SHARED MEDIA EXPORT DIRECTORY PRESENT: $mediaPresent"
Write-Host 'READ-ONLY SOURCE INVENTORY / NO BUILD OR PUBLISH / MEDIA AND RIGHTS NOT VERIFIED'
)) { continue }
    $id = 0L
    if (-not [long]::TryParse($Matches[1], [ref]$id)) { continue }
    if ($directory.Attributes -band [IO.FileAttributes]::ReparsePoint) {
        Write-Warning "OccN $id skipped: junction or symlink."
        continue
    }
    $missing = @($required | Where-Object { -not (Test-PlainFile (Join-Path $directory.FullName $_)) })
    $translationsPresent = @($translations | Where-Object { Test-PlainFile (Join-Path $directory.FullName $_) })
    $title = ''
    $identityOk = $false
    if (Test-PlainFile (Join-Path $directory.FullName 'Occasion.csv')) {
        try {
            $rows = @(Import-Csv -LiteralPath (Join-Path $directory.FullName 'Occasion.csv') -Encoding UTF8)
            if ($rows.Count -eq 1 -and $null -ne $rows[0].PSObject.Properties['OccN'] -and
                $null -ne $rows[0].PSObject.Properties['Occasion']) {
                $rowId = 0L
                $identityOk = [long]::TryParse([string]$rows[0].OccN, [ref]$rowId) -and $rowId -eq $id
                if ($identityOk) { $title = ([string]$rows[0].Occasion).Trim() }
            }
        } catch {
            Write-Warning "OccN $id identity CSV could not be read."
        }
    }
    $status = 'SOURCE_FILES_PRESENT'
    if (-not $identityOk -or [string]::IsNullOrWhiteSpace($title)) { $status = 'IDENTITY_REVIEW_REQUIRED' }
    elseif ($missing.Count -ne 0) { $status = 'REQUIRED_FILES_MISSING' }
    elseif ($translationsPresent.Count -ne 0 -and $translationsPresent.Count -ne $translations.Count) {
        $status = 'TRANSLATION_EXPORT_INCOMPLETE'
    }
    [pscustomobject]@{
        OccN = $id
        Title = $title
        ExportStatus = $status
        MissingCsv = ($missing -join ', ')
    }
})

if ($results.Count -eq 0) { Write-Warning 'No occasion exports found.' }
else { $results | Sort-Object OccN | Format-List }
$media = Get-Item -LiteralPath (Join-Path $exports.FullName 'media') -ErrorAction SilentlyContinue
$mediaPresent = ($null -ne $media -and $media.PSIsContainer -and
    -not ($media.Attributes -band [IO.FileAttributes]::ReparsePoint))
Write-Host "SHARED MEDIA EXPORT DIRECTORY PRESENT: $mediaPresent"
Write-Host 'READ-ONLY SOURCE INVENTORY / NO BUILD OR PUBLISH / MEDIA AND RIGHTS NOT VERIFIED'
