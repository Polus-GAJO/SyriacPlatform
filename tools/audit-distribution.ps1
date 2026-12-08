param(
    [Parameter(Mandatory=$true)][string]$MediaLibraryRoot,
    [Parameter(Mandatory=$true)][string[]]$ApkPaths
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$root = Get-Item -LiteralPath $MediaLibraryRoot
if (-not $root.PSIsContainer) { throw 'Media library must be a directory.' }
function Sum-Bytes($values) {
    $sum = ($values | Measure-Object -Sum).Sum
    return [long]$sum
}
# Do not traverse directory junctions or symbolic links.
function Get-RegularFiles([System.IO.DirectoryInfo]$directory) {
    foreach ($entry in Get-ChildItem -LiteralPath $directory.FullName -Force) {
        if ($entry.Attributes -band [IO.FileAttributes]::ReparsePoint) {
            Write-Warning "Skipped reparse point: $($entry.FullName)"
        } elseif ($entry.PSIsContainer) {
            Get-RegularFiles $entry
        } else { $entry }
    }
}
$files = @(Get-RegularFiles $root)
"LIBRARY files=$($files.Count) bytes=$(Sum-Bytes ($files | ForEach-Object { $_.Length }))"
foreach ($group in $files | Group-Object Extension | Sort-Object Name) {
    "LIBRARY_TYPE extension=$($group.Name) files=$($group.Count) bytes=$(Sum-Bytes $group.Group.Length)"
}
foreach ($file in $files | Sort-Object Length -Descending | Select-Object -First 10) {
    "LIBRARY_LARGEST bytes=$($file.Length) path=$($file.FullName)"
}
foreach ($path in $ApkPaths) {
    $apk = Get-Item -LiteralPath $path
    $zip = [IO.Compression.ZipFile]::OpenRead($apk.FullName)
    try {
        $entries = @($zip.Entries | Where-Object { -not $_.FullName.EndsWith('/') })
        "APK path=$($apk.FullName) bytes=$($apk.Length) entries=$($entries.Count) expandedBytes=$(Sum-Bytes ($entries | ForEach-Object { $_.Length })) compressedEntryBytes=$(Sum-Bytes $entries.CompressedLength)"
        $groups = $entries | Group-Object {
            if ($_.FullName -match '^assets/(shhimo|occasion)(/|$)') { "assets/$($Matches[1])" }
            elseif ($_.FullName -match '^assets/composeResources/') { 'assets/composeResources' }
            elseif ($_.FullName -match '^([^/]+)/') { $Matches[1] }
            else { 'root' }
        }
        foreach ($group in $groups | Sort-Object Name) {
            "APK_GROUP name=$($group.Name) entries=$($group.Count) bytes=$(Sum-Bytes $group.Group.Length) compressedBytes=$(Sum-Bytes $group.Group.CompressedLength)"
        }
        $backup = @($entries | Where-Object { $_.FullName -match '(?i)^assets/.*(?:backup|\.bak|\.old)' })
        "APK_BACKUP_CANDIDATES count=$($backup.Count)"
        $backup | ForEach-Object { "APK_BACKUP_CANDIDATE $($_.FullName)" }
        foreach ($entry in $entries | Sort-Object Length -Descending | Select-Object -First 10) {
            "APK_LARGEST bytes=$($entry.Length) compressedBytes=$($entry.CompressedLength) path=$($entry.FullName)"
        }
    } finally { $zip.Dispose() }
}
