#Requires -Version 5.1
# Dedicated production CONTENT publisher key only. No catalog signing or deployment.
[CmdletBinding()]
param([switch]$ResumePublicPin)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

if (-not $env:LOCALAPPDATA) { throw 'LOCALAPPDATA is missing.' }
$root = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot)).TrimEnd('\') + '\'
$local = [IO.Path]::GetFullPath($env:LOCALAPPDATA)
$keyDir = [IO.Path]::GetFullPath((Join-Path $local 'SyriacPlatform\OccasionProductionPublisher-v1'))
if (($keyDir.TrimEnd('\') + '\').StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'The publisher key must be outside the repository.'
}
function Assert-NoReparsePath([string]$Path) {
    $current = [IO.Path]::GetFullPath($Path)
    while ($current) {
        $item = Get-Item -LiteralPath $current -Force -ErrorAction SilentlyContinue
        if ($null -ne $item) {
            if (($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) {
                throw 'A publisher key path must not use a junction or symlink.'
            }
        }
        $parent = Split-Path -Parent $current
        if (-not $parent -or $parent -eq $current) { break }
        $current = $parent
    }
}
Assert-NoReparsePath $keyDir
$key = Join-Path $keyDir 'occasion-production-publisher-v1.p12'
$pin = Join-Path $keyDir 'occasion-production-publisher-v1-public.json'
$helper = Join-Path $PSScriptRoot 'publication\PublisherPublicPin.java'
if (-not (Test-Path -LiteralPath $helper -PathType Leaf)) { throw 'Publisher pin verifier missing.' }
Assert-NoReparsePath $key
Assert-NoReparsePath $pin

# Use a single JDK for the keytool and the Java 11+ source launcher.
$candidates = @()
if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME 'bin') }
if ($env:ProgramFiles) { $candidates += (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr\bin') }
$command = Get-Command keytool.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
if ($null -ne $command) { $candidates += (Split-Path -Parent $command.Source) }
$bin = $candidates | Where-Object {
    (Test-Path -LiteralPath (Join-Path $_ 'keytool.exe') -PathType Leaf) -and
    (Test-Path -LiteralPath (Join-Path $_ 'java.exe') -PathType Leaf)
} | Select-Object -First 1
if (-not $bin) { throw 'JDK missing. Use the Android Studio JDK or JAVA_HOME.' }
$keytool = Join-Path $bin 'keytool.exe'
$java = Join-Path $bin 'java.exe'

if (Test-Path -LiteralPath $pin) {
    throw 'Public pin already exists. No key or pin overwritten. Keep the existing publisher and its backup.'
}
if ($ResumePublicPin) {
    if (-not (Test-Path -LiteralPath $key -PathType Leaf)) { throw 'No existing publisher key to resume.' }
    Write-Host 'RESUME EXISTING PRODUCTION PUBLISHER PUBLIC PIN ONLY'
} else {
    if (Test-Path -LiteralPath $key) {
        throw 'Publisher key already exists. If pin creation was interrupted, use -ResumePublicPin. Do not generate another key.'
    }
    Write-Host 'Creates one encrypted P-256 CONTENT publisher key in your local Windows profile.'
    Write-Host 'This is NOT your Play upload key or an entitlement authority key.'
    Write-Host 'No catalog, service, app, upload, or purchase will be authorized.'
    if ((Read-Host 'Type CREATE OCCASION PUBLISHER KEY to continue') -cne 'CREATE OCCASION PUBLISHER KEY') {
        throw 'Cancelled before key generation.'
    }
    if (-not (Test-Path -LiteralPath $keyDir)) {
        New-Item -ItemType Directory -Path $keyDir -ErrorAction Stop | Out-Null
    }
    Assert-NoReparsePath $keyDir
    if (Test-Path -LiteralPath $key) { throw 'Publisher key appeared; refusing to overwrite.' }
    Write-Host 'Choose a strong new password; keep it separately in a password manager. Do not send it in chat.'
    & $keytool -genkeypair -alias occasion-production-publisher-v1 -keystore $key -storetype PKCS12 -keyalg EC -groupname secp256r1 -sigalg SHA256withECDSA -validity 10000 -dname 'CN=SyriacPlatform Occasion Production Content Publisher v1'
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $key -PathType Leaf)) {
        throw 'Key generation not confirmed. Preserve any retained file for review; never overwrite it.'
    }
}
Assert-NoReparsePath $key
Assert-NoReparsePath $pin
Write-Host 'Enter that same password once to verify key possession and export only the PUBLIC pin.'
& $java $helper $key $pin
if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $pin -PathType Leaf)) {
    throw 'Public pin verification failed. Keep the existing key; use -ResumePublicPin only after reviewing the error.'
}
Write-Host "PUBLIC PIN FILE: $pin"
Write-Host "ENCRYPTED PRIVATE KEY LOCAL ONLY: $key"
Write-Host 'BACKUP REQUIRED: keep a verified encrypted private-key copy in a separate secure location before relying on the publisher.'
Write-Host 'PRODUCTION CONTENT PUBLISHER KEY PREPARED / NO CATALOG SIGNED / NO CLOUD WRITE / BACKUP NOT YET CONFIRMED'
