#Requires -Version 5.1
# Isolated unsigned AAB only. No sign, upload, install or account action.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$platform = Join-Path $root 'platform'
$fixture = Join-Path $platform 'playStoreFixture'
$gradle = Join-Path $platform 'gradlew.bat'
$bundle = Join-Path $fixture 'app\build\outputs\bundle\release\app-release.aab'
$unsignedBundle = Join-Path $fixture 'app\build\outputs\bundle\release\app-release-unsigned.aab'
$sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
if (-not (Test-Path -LiteralPath $sdk -PathType Container)) {
    throw 'Default Android SDK missing. No bundle built.'
}
# Preserve accepted version-1 artifacts before a new build can replace its output.
# The archive is ignored build output, not a substitute for an external backup.
$releaseDir = Split-Path -Parent $bundle
if (Test-Path -LiteralPath (Join-Path $releaseDir 'app-release-v4-signed.aab')) {
    throw 'Signed version-4 output already exists. Retain it; do not rebuild.'
}
$archive = Join-Path $fixture 'app\build\accepted-v1'
$accepted = @(
    @{ Path = $bundle; Name = 'app-release.aab'; Sha = '68dea3a2b908a23fe643ed5a3e15dfd01b24b2033007484116427ea9551b98b4' },
    @{ Path = $unsignedBundle; Name = 'app-release.aab'; Sha = '68dea3a2b908a23fe643ed5a3e15dfd01b24b2033007484116427ea9551b98b4' },
    @{ Path = (Join-Path $releaseDir 'app-release-signed.aab'); Name = 'app-release-signed.aab'; Sha = '48454b0150e77e0a9d29c885c97d4205ba81c2b28fa24340a2c2653ab5b9d590' }
)
foreach ($item in $accepted) {
    if (-not (Test-Path -LiteralPath $item.Path -PathType Leaf)) { continue }
    $digest = (Get-FileHash -LiteralPath $item.Path -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($digest -cne $item.Sha) {
        if ($item.Name -ceq 'app-release-signed.aab') { throw 'Unexpected previous signed output. Preserve it and inspect before rebuilding.' }
        continue
    }
    New-Item -ItemType Directory -Path $archive -Force | Out-Null
    $saved = Join-Path $archive $item.Name
    if (-not (Test-Path -LiteralPath $saved)) { [IO.File]::Copy($item.Path, $saved, $false) }
    if ((Get-FileHash -LiteralPath $saved -Algorithm SHA256).Hash.ToLowerInvariant() -cne $item.Sha) {
        throw 'Accepted v1 archive digest mismatch. Stop before build.'
    }
    Write-Host "PLAY INTERNAL ACCEPTED V1 PRESERVED: $saved"
}

# Preserve the exact accepted V2 unsigned and signed artifacts before removing
# old build outputs. Never overwrite or accept a different signed artifact.
$v2Dir = Join-Path $fixture 'app\build\accepted-v2'
$v2Signed = Join-Path $releaseDir 'app-release-v2-signed.aab'
$v2UnsignedSha = 'a9526d0cfcbfa34be4cf98ff864dd1c8cbae8b29b6b7c2bc24a1e8e15061863c'
$v2SignedSha = '5d50eafdf9b25823224c983c441d7df49ab44ed7cfc3d59d0ad3952896dff480'
$acceptedV2 = @(
    @{ Sources = @($bundle, $unsignedBundle); Name = 'app-release.aab'; Sha = $v2UnsignedSha },
    @{ Sources = @($v2Signed); Name = 'app-release-v2-signed.aab'; Sha = $v2SignedSha }
)
$v2Present = (Test-Path -LiteralPath $v2Signed) -or (Test-Path -LiteralPath $v2Dir)
foreach ($item in $acceptedV2) {
    $saved = Join-Path $v2Dir $item.Name
    foreach ($source in $item.Sources) {
        if (-not (Test-Path -LiteralPath $source -PathType Leaf)) { continue }
        $digest = (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($digest -cne $item.Sha) {
            if ($item.Name -ceq 'app-release-v2-signed.aab') {
                throw 'Unexpected signed v2 output. Preserve it; stop before build.'
            }
            continue
        }
        $v2Present = $true
        New-Item -ItemType Directory -Path $v2Dir -Force | Out-Null
        if (-not (Test-Path -LiteralPath $saved)) { [IO.File]::Copy($source, $saved, $false) }
    }
    if (Test-Path -LiteralPath $saved -PathType Leaf) {
        if ((Get-FileHash -LiteralPath $saved -Algorithm SHA256).Hash.ToLowerInvariant() -cne $item.Sha) {
            throw 'Accepted v2 archive digest mismatch. Stop before build.'
        }
        Write-Host "PLAY INTERNAL ACCEPTED V2 PRESERVED: $saved"
    }
}
if ($v2Present) {
    foreach ($item in $acceptedV2) {
        $saved = Join-Path $v2Dir $item.Name
        if (-not (Test-Path -LiteralPath $saved -PathType Leaf)) {
            throw 'Accepted v2 archive incomplete. Restore the exact previous artifacts before building.'
        }
    }
}

# Preserve exact version-3 accepted artifacts before replacing unsigned output.
$v3Dir = Join-Path $fixture 'app\build\accepted-v3'
$v3Signed = Join-Path $releaseDir 'app-release-v3-signed.aab'
$v3Present = (Test-Path -LiteralPath $v3Signed) -or (Test-Path -LiteralPath $v3Dir)
$acceptedV3 = @(
    @{ Sources = @($bundle, $unsignedBundle); Name = 'app-release.aab'; Sha = 'd7140de445a4742dc2c82ceb6152d230795fcc6898501ce6f0dbd5ff1f7c9ab7' },
    @{ Sources = @($v3Signed); Name = 'app-release-v3-signed.aab'; Sha = 'cfd10ea3b935daab79fab21c83d1034de6466f961125c8b5bac59a561c766e1a' }
)
foreach ($item in $acceptedV3) {
    $saved = Join-Path $v3Dir $item.Name
    foreach ($source in $item.Sources) {
        if (-not (Test-Path -LiteralPath $source -PathType Leaf)) { continue }
        $digest = (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($digest -cne $item.Sha) {
            if ($item.Name -ceq 'app-release-v3-signed.aab') { throw 'Unexpected signed v3. Preserve it; stop.' }
            continue
        }
        $v3Present = $true
        New-Item -ItemType Directory -Path $v3Dir -Force | Out-Null
        if (-not (Test-Path -LiteralPath $saved)) { [IO.File]::Copy($source,$saved,$false) }
    }
    if (Test-Path -LiteralPath $saved -PathType Leaf) {
        if ((Get-FileHash -LiteralPath $saved -Algorithm SHA256).Hash.ToLowerInvariant() -cne $item.Sha) {
            throw 'Accepted v3 archive digest mismatch. Stop.'
        }
        Write-Host "PLAY INTERNAL ACCEPTED V3 PRESERVED: $saved"
    }
}
if ($v3Present) {
    foreach ($item in $acceptedV3) {
        if (-not (Test-Path -LiteralPath (Join-Path $v3Dir $item.Name) -PathType Leaf)) {
            throw 'Accepted v3 archive incomplete. Restore exact artifacts before building.'
        }
    }
}

$previousSdk = $env:ANDROID_HOME
try {
    $env:ANDROID_HOME = $sdk
    foreach ($candidate in @($bundle, $unsignedBundle)) {
        if (Test-Path -LiteralPath $candidate) { Remove-Item -LiteralPath $candidate -Force }
    }
    & $gradle '-p' $fixture ':app:bundleRelease' '-PplayStoreFixtureBundle=true' '--no-build-cache' '--no-configuration-cache' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'Internal fixture build failed. No upload performed.' }
} finally {
    $env:ANDROID_HOME = $previousSdk
}
$found = @(@($bundle, $unsignedBundle) | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf })
if ($found.Count -ne 1) { throw 'Expected exactly one new unsigned bundle.' }
$built = $found[0]
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($built)
try {
    $paths = @($zip.Entries | ForEach-Object FullName)
    if (($paths -cnotcontains 'BundleConfig.pb') -or
        ($paths -cnotcontains 'base/manifest/AndroidManifest.xml') -or
        ($paths -cnotcontains 'base/dex/classes.dex')) {
        throw 'Missing required Android App Bundle entries.'
    }
    $unexpected = @($paths | Where-Object {
        $_ -cnotmatch '^(base/|BUNDLE-METADATA/|META-INF/|BundleConfig\.pb$)' -or
        $_ -cmatch '^base/assets/|^base/lib/|^META-INF/[^/]+\.(SF|RSA|DSA|EC)$'
    })
    if ($unexpected.Count -ne 0) { throw 'Unexpected module, assets, native libraries or signature. No upload performed.' }
} finally { $zip.Dispose() }
$sha = (Get-FileHash -Algorithm SHA256 -LiteralPath $built).Hash.ToLowerInvariant()
Write-Host 'PLAY INTERNAL FIXTURE UNSIGNED BUNDLE STRUCTURE OK / NO ASSETS / NO NATIVE LIBS'
Write-Host "PLAY INTERNAL FIXTURE SHA256: $sha"
Write-Host "PLAY INTERNAL FIXTURE UNSIGNED BUNDLE: $built"
Write-Host 'PLAY INTERNAL FIXTURE BUILT / NOT SIGNED / NOT UPLOADED'
Write-Host 'STOP: inspect the actual bundle manifest with bundletool before signing or upload.'

