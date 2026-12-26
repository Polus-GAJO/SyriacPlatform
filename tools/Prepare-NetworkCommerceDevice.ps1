#Requires -Version 5.1
# Public synthetic assets only. Build the isolated debug APK; do NOT sideload,
# since the approved test must be installed through Google Play.
[CmdletBinding()]
param([string]$PublicZip = (Join-Path $env:USERPROFILE 'Downloads\public-fixture.zip'))
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
throw 'The original debug fixture is retired. Use Prepare-NetworkCommerceInternalRelease.ps1 for the corrected internal v3 AAB. Do not uninstall or clear phone data.'
$root=Split-Path -Parent $PSScriptRoot
$platform=Join-Path $root 'platform'
$state=Join-Path $env:LOCALAPPDATA 'SyriacPlatform\NetworkCommerceFixture-v1'
$public=Join-Path $state 'public'
$node=(Get-Command node.exe -ErrorAction Stop).Source
$verify=Join-Path $PSScriptRoot 'play-commerce-proof/network-library/verify-public.mjs'
if (-not (Test-Path -LiteralPath $public)) {
    if (-not (Test-Path -LiteralPath $PublicZip -PathType Leaf)){throw 'Download public-fixture.zip from Cloud Shell first.'}
    $null=New-Item -ItemType Directory -Path $state -Force
    # Inspect archive names before extraction; never extract private files,
    # paths outside the destination, or arbitrary content.
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $z=[IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $PublicZip).Path)
    try {
        $files=@($z.Entries | Where-Object {$_.Name} | ForEach-Object {$_.FullName})
        $expected=@('app-assets/commerce-network/catalog.json','app-assets/commerce-network/config.json',
            'app-assets/commerce-network/catalog-signature.hex','app-assets/commerce-network/free-archive.base64')
        if($files.Count -ne 5 -or @($files | Where-Object {$_ -cmatch '^occasion-990012-[a-f0-9]{64}\.zip$'}).Count -ne 1 -or
           @($expected | Where-Object {$files -cnotcontains $_}).Count -ne 0 -or
           @($z.Entries | Where-Object {$_.Length -gt 90000 -or (-not $_.Name -and $_.FullName -cnotin @('app-assets/','app-assets/commerce-network/'))}).Count -ne 0){
            throw 'Unexpected public ZIP inventory.'
        }
    } finally {$z.Dispose()}
    Expand-Archive -LiteralPath $PublicZip -DestinationPath $public
}
$v=& $node $verify $public
if($LASTEXITCODE -ne 0){throw 'Public fixture verification failed; do not regenerate or overwrite.'}
$cfg=($v -join '') | ConvertFrom-Json
$assets=Join-Path $public 'app-assets'
$sdk=Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$aapt=Get-ChildItem -LiteralPath (Join-Path $sdk 'build-tools') -Directory | Sort-Object Name -Descending |
    ForEach-Object {Join-Path $_.FullName 'aapt2.exe'} | Where-Object {Test-Path -LiteralPath $_ -PathType Leaf} | Select-Object -First 1
if(-not $aapt){throw 'Android build-tools aapt2.exe is required.'}
$apk=Join-Path $platform 'build\commerce-network-sandbox\commerceNetworkSandbox\outputs\apk\debug\commerceNetworkSandbox-debug.apk'
Push-Location $platform
try {
    & .\gradlew.bat ':commerceNetworkSandbox:assembleDebug' '-PoccasionCommerceNetworkSandbox=true' "-PoccasionCommerceNetworkAssets=$assets" '--console=plain'
    if($LASTEXITCODE -ne 0){throw 'Network fixture build failed.'}
} finally {Pop-Location}
$badging=@(& $aapt dump badging $apk)
if($LASTEXITCODE -ne 0 -or -not ($badging -cmatch "^package: name='org\.syriacplatform\.sandbox\.commerce' ") -or
    -not ($badging -cmatch '^application-debuggable$') -or
    -not ($badging -cmatch "launchable-activity: name='org\.syriacplatform\.sandbox\.commerce\.NetworkCommerceActivity'")){
    throw 'Unexpected APK identity.'
}
$permissions=@(& $aapt dump permissions $apk)
if($LASTEXITCODE -ne 0 -or -not ($permissions -match 'android\.permission\.INTERNET') -or -not ($permissions -match 'com\.android\.vending\.BILLING')){
    throw 'Network or billing permission missing.'
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$z=[IO.Compression.ZipFile]::OpenRead($apk)
try {
    $expected=@('catalog.json','config.json','catalog-signature.hex','free-archive.base64')
    $actual=@($z.Entries | Where-Object {$_.FullName.StartsWith('assets/commerce-network/') -and $_.Name} | ForEach-Object {$_.Name})
    if(@(Compare-Object ($expected|Sort-Object) ($actual|Sort-Object) -CaseSensitive).Count -ne 0 -or
        @($z.Entries | Where-Object {$_.FullName -match '^assets/(occasion-library|remote-occasion-sandbox)/|/files/(manifest\.json$|content/|media/)|occasion-990012-.*\.zip'}).Count -ne 0){
        throw 'Unexpected APK assets.'
    }
    foreach($name in $expected){
        $entry=$z.GetEntry("assets/commerce-network/$name")
        $stream=$entry.Open()
        try {$actualHash=(Get-FileHash -InputStream $stream -Algorithm SHA256).Hash} finally {$stream.Dispose()}
        $expectedHash=(Get-FileHash -LiteralPath (Join-Path $assets "commerce-network/$name") -Algorithm SHA256).Hash
        if($actualHash -cne $expectedHash){throw 'APK asset digest mismatch.'}
    }
} finally {$z.Dispose()}
Write-Host 'NETWORK FIXTURE APK ID / DEBUG / EXACT PUBLIC ASSETS / NO PAID ZIP VERIFIED'
Write-Host "CATALOG SHA256: $($cfg.catalogSha256)"
Write-Host "APK: $apk"
Write-Host 'NOT INSTALLED / NOT UPLOADED / NO PURCHASE'
