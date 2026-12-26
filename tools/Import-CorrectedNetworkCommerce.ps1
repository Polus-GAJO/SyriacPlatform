#Requires -Version 5.1
# Only public synthetic assets, original public configuration retained as migration evidence.
[CmdletBinding()]
param([string]$PublicZip=(Join-Path $env:USERPROFILE 'Downloads\syriac-network-public-corrected-v2.zip'))
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$state=Join-Path $env:LOCALAPPDATA 'SyriacPlatform\NetworkCommerceFixture-v2'
$old=Join-Path $env:LOCALAPPDATA 'SyriacPlatform\NetworkCommerceFixture-v1\public'
$public=Join-Path $state 'public'
$assets=Join-Path $state 'build-assets'
$node=(Get-Command node.exe -ErrorAction Stop).Source
$verify=Join-Path $PSScriptRoot 'play-commerce-proof/network-library/verify-transition.mjs'
$names=@('catalog.json','config.json','catalog-signature.hex','free-archive.base64')
if(-not (Test-Path -LiteralPath $old -PathType Container)){throw 'Retained original Windows public assets missing.'}
if(-not (Test-Path -LiteralPath $public -PathType Container)){
    if(-not (Test-Path -LiteralPath $PublicZip -PathType Leaf)){throw "Download corrected public ZIP first: $PublicZip"}
    $null=New-Item -ItemType Directory -Path $state -Force
    $staged=Join-Path $state ('pending-'+[Guid]::NewGuid().ToString('N'))
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $z=[IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $PublicZip).Path)
    try {
        $expected=@($names | ForEach-Object {"app-assets/commerce-network/$_"})
        $expected+='occasion-990012-377a4ed987e19e5828b56688140857eb52d0579d3feb798580a14e8c53d204a7.zip'
        $actual=@($z.Entries | Where-Object {$_.Name} | ForEach-Object {$_.FullName})
        if($actual.Count -ne 5 -or @($expected | Where-Object {$actual -cnotcontains $_}).Count -ne 0 -or
           @($z.Entries | Where-Object {$_.Length -gt 90000 -or (-not $_.Name -and $_.FullName -cnotin @('app-assets/','app-assets/commerce-network/'))}).Count -ne 0){
            throw 'Corrected ZIP inventory refused.'
        }
        $null=New-Item -ItemType Directory -Path (Join-Path $staged 'app-assets\commerce-network') -Force
        foreach($name in $expected){
            $entry=$z.GetEntry($name)
            $in=$entry.Open()
            try {
                $out=[IO.File]::Open((Join-Path $staged $name),[IO.FileMode]::CreateNew)
                try {$in.CopyTo($out)} finally {$out.Dispose()}
            } finally {$in.Dispose()}
        }
    } finally {$z.Dispose()}
    & $node $verify $old $staged | Out-Null
    if($LASTEXITCODE -ne 0){throw 'Corrected archive verification failed; retained files untouched.'}
    [IO.Directory]::Move($staged,$public)
}
$v=& $node $verify $old $public
if($LASTEXITCODE -ne 0){throw 'Corrected transition verification failed.'}
$cfg=($v -join '') | ConvertFrom-Json
$source=Join-Path $public 'app-assets\commerce-network'
$target=Join-Path $assets 'commerce-network'
if(-not (Test-Path -LiteralPath $assets)){
    $staged=Join-Path $state ('assets-'+[Guid]::NewGuid().ToString('N'))
    $dest=Join-Path $staged 'commerce-network'
    $null=New-Item -ItemType Directory -Path $dest -Force
    foreach($name in $names){Copy-Item -LiteralPath (Join-Path $source $name) -Destination (Join-Path $dest $name)}
    Copy-Item -LiteralPath (Join-Path $old 'app-assets\commerce-network\config.json') -Destination (Join-Path $dest 'previous-config.json')
    [IO.Directory]::Move($staged,$assets)
}
if(@(Get-ChildItem -LiteralPath $assets -Force).Count -ne 1 -or @(Get-ChildItem -LiteralPath $target -Force).Count -ne 5){throw 'Unexpected build asset inventory.'}
foreach($name in $names){
    if((Get-FileHash -LiteralPath (Join-Path $source $name) -Algorithm SHA256).Hash -cne
       (Get-FileHash -LiteralPath (Join-Path $target $name) -Algorithm SHA256).Hash){throw 'Build asset changed.'}
}
if((Get-FileHash -LiteralPath (Join-Path $target 'previous-config.json') -Algorithm SHA256).Hash.ToLowerInvariant() -cne $cfg.previousConfigSha256){throw 'Previous config digest mismatch.'}
Write-Host 'CORRECTED PUBLIC ASSETS AND ORIGINAL MIGRATION CONFIG VERIFIED / NO CLOUD WRITE'
