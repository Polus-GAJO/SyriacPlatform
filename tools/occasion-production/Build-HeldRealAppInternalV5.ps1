#Requires -Version 5.1
# Local unsigned bundle of the real app only. Fresh detached worktree prevents
# ignored author content, development configuration and stale build intermediates
# from entering this candidate. Only the exact approved JPEG is staged.
# Preserve every output; do not sign or upload.
[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][ValidatePattern('^[0-9a-fA-F]{64}$')][string]$ParchmentSha256,
    [ValidateRange(1,10)][int]$Attempt = 1
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
# Each explicitly selected attempt gets a distinct path. A failed or successful
# prior attempt is never overwritten or removed, and no retry is automatic.
$candidateName = (Split-Path -Leaf $repo) + '-v5-candidate'
if ($Attempt -gt 1) { $candidateName += "-$Attempt" }
$candidate = Join-Path (Split-Path -Parent $repo) $candidateName
$accepted = '566d7f4103e18282cce96aca6140e691c935f00e'
function Assert-Clean([string]$Root, [string]$Expected) {
    $status = @(& git -C $Root status --porcelain --untracked-files=all)
    if ($LASTEXITCODE -ne 0 -or $status.Count -ne 0) { throw 'STOP: Source worktree is not clean.' }
    $actual = @(& git -C $Root rev-parse HEAD)
    if ($LASTEXITCODE -ne 0 -or $actual.Count -ne 1 -or $actual[0] -cne $Expected) {
        throw 'STOP: Source changed. Preserve all outputs.'
    }
}
$heads = @(& git -C $repo rev-parse HEAD)
if ($LASTEXITCODE -ne 0 -or $heads.Count -ne 1 -or $heads[0] -cnotmatch '^[0-9a-f]{40}$') {
    throw 'STOP: Invalid source commit.'
}
$head = $heads[0]
& git -C $repo merge-base --is-ancestor $accepted $head
if ($LASTEXITCODE -ne 0) { throw 'STOP: Accepted real-app compile source missing.' }
Assert-Clean $repo $head
$ParchmentSha256 = $ParchmentSha256.ToLowerInvariant()
if (-not $ParchmentSha256.StartsWith('a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7')) { throw 'STOP: Approved parchment prefix differs.' }
$image = Join-Path (Split-Path -Parent $repo) 'SyriacPlatform\platform\shared\src\androidMain\assets\shhimo-parchment.jpg'
$baseline = Join-Path (Split-Path -Parent $repo) ((Split-Path -Leaf $repo) + '-v4-candidate\platform\androidApp\build\outputs\bundle\release\androidApp-release.aab')
function Assert-Parchment([string]$Path) {
    $item = Get-Item -LiteralPath $Path -Force
    if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $item.Length -ne 404122 -or
        (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant() -cne $ParchmentSha256) {
        throw 'STOP: Original parchment image differs.'
    }
}
function Assert-Baseline {
    $item = Get-Item -LiteralPath $baseline -Force
    if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $item.Length -ne 15029551 -or
        (Get-FileHash -LiteralPath $baseline -Algorithm SHA256).Hash.ToLowerInvariant() -cne '52835237bfb94afa5c7d98e881c7b6010d22d78359da755bd51f9d6ddddc1aa7') {
        throw 'STOP: Retained V4 baseline differs.'
    }
}
Assert-Parchment $image
Assert-Baseline
if (Test-Path -LiteralPath $candidate) { throw 'STOP: Candidate directory already exists; preserve it, do not retry blindly.' }
if (-not $env:ANDROID_HOME) {
    if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT }
    else { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
}
if (-not (Test-Path -LiteralPath (Join-Path $env:ANDROID_HOME 'platforms\android-36\android.jar') -PathType Leaf)) {
    throw 'STOP: Android SDK 36 missing. Review existing SDK path.'
}
if ($env:ANDROID_SDK_ROOT -and
    ([IO.Path]::GetFullPath($env:ANDROID_HOME).TrimEnd('\') -ine [IO.Path]::GetFullPath($env:ANDROID_SDK_ROOT).TrimEnd('\'))) {
    throw 'STOP: Android SDK environment paths disagree.'
}
if (-not $env:JAVA_HOME) {
    $studioJdk = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (-not (Test-Path -LiteralPath (Join-Path $studioJdk 'bin\java.exe') -PathType Leaf)) { throw 'STOP: JAVA_HOME missing.' }
    $env:JAVA_HOME = $studioJdk
}
if (-not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe') -PathType Leaf)) { throw 'STOP: JDK missing.' }
Write-Host "SOURCE_COMMIT=$head"
Write-Host "BUILD_ATTEMPT=$Attempt"
Write-Host "FRESH_WORKTREE=$candidate"
Write-Host 'REAL MADDONO APP / VERSION 5 / LOCAL UNSIGNED BUNDLE ONLY'
Write-Host 'Copy only the pinned visual JPEG. No signing, upload, bundled author content, deployment, purchases or gate change. Dependency downloads may occur.'
if ((Read-Host 'Type BUILD HELD MADDONO REAL APP V5 to continue') -cne 'BUILD HELD MADDONO REAL APP V5') {
    throw 'STOP: Confirmation not supplied.'
}
Assert-Clean $repo $head
if (Test-Path -LiteralPath $candidate) { throw 'STOP: Candidate directory appeared.' }
& git -C $repo worktree add --detach $candidate $head
if ($LASTEXITCODE -ne 0) { throw 'STOP: Fresh worktree creation failed; preserve outputs.' }
Assert-Clean $candidate $head
$ignored = @(& git -C $candidate ls-files --others --ignored --exclude-standard)
if ($LASTEXITCODE -ne 0 -or $ignored.Count -ne 0) { throw 'STOP: Unexpected ignored inputs in fresh worktree.' }
$platform = Join-Path $candidate 'platform'
$gradle = Join-Path $platform 'gradlew.bat'
$build = Join-Path $platform 'androidApp\build'
if ((Test-Path -LiteralPath $build) -or (Test-Path -LiteralPath (Join-Path $platform 'shared\build')) -or
    (Test-Path -LiteralPath (Join-Path $candidate 'development-content.properties')) -or
    (Test-Path -LiteralPath (Join-Path $platform 'local.properties'))) {
    throw 'STOP: Unexpected generated or local configuration inputs.'
}
$assetDir = Join-Path $build 'held-v5-ui-assets'
New-Item -ItemType Directory -Path $build -ErrorAction Stop | Out-Null
New-Item -ItemType Directory -Path $assetDir -ErrorAction Stop | Out-Null
$stagedImage = Join-Path $assetDir 'shhimo-parchment.jpg'
Assert-Parchment $image
[IO.File]::Copy($image,$stagedImage,$false)
Assert-Parchment $stagedImage
Push-Location $platform
try {
    & $gradle ':androidApp:bundleRelease' '-PoccasionProductionInternalBundle=true' '-PoccasionProductionFreeLibraryInternalBundle=true' '-PoccasionProductionFreeLibraryUiInternalBundle=true' "-PoccasionProductionParchmentSha256=$ParchmentSha256" '--no-daemon' '--no-build-cache' '--no-configuration-cache' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'STOP: Real-app unsigned build failed. Preserve outputs.' }
} finally { Pop-Location }
$bundles = @(Get-ChildItem -LiteralPath (Join-Path $build 'outputs\bundle\release') -File -Filter '*.aab')
if ($bundles.Count -ne 1) { throw 'STOP: Expected one unsigned AAB.' }
$aab = $bundles[0]
if (($aab.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $aab.Length -le 0 -or $aab.Length -gt 100MB) {
    throw 'STOP: Unexpected AAB file or size.'
}
Assert-Clean $candidate $head
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($aab.FullName)
$inventory = New-Object 'System.Collections.Generic.List[string]'
$assets = New-Object 'System.Collections.Generic.List[string]'
$native = New-Object 'System.Collections.Generic.List[string]'
$roots = New-Object 'System.Collections.Generic.List[string]'
$seen = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)
$total = [long]0
$dex = 0
try {
    foreach ($entry in $zip.Entries) {
        $name = $entry.FullName
        if ($name -match '[\x00-\x1f\x7f\\:]' -or $name.StartsWith('/') -or $name.EndsWith('/') -or
            $name -match '(^|/)\.\.?(/|$)|//' -or -not $seen.Add($name)) {
            throw 'STOP: Unsafe or duplicate bundle entry.'
        }
        if ($name -cnotmatch '^(BundleConfig\.pb$|BUNDLE-METADATA/|base/)' -or
            $name -match '(?i)^(META-INF/)|\.(p12|jks|keystore|pem|key|accdb|sqlite3?|db|zip|mp3|wav|m4a|mp4|pdf)$' -or
            $name -match '(?i)(^|/)(occasion-library|remote-occasion-sandbox|content/occasions\.json|occasions\.json)(/|$)' -or
            $name -match '(?i)(^|/)META-INF/[^/]+\.(SF|RSA|DSA|EC)$') {
            throw "STOP: Unexpected module, signature, private or content file: $name"
        }
        $total += $entry.Length
        if ($zip.Entries.Count -gt 30000 -or $total -gt 350MB) { throw 'STOP: Expanded bundle bounds.' }
        $inventory.Add("$name | $($entry.Length)")
        if ($name -cmatch '^base/dex/classes[0-9]*\.dex$') { $dex++ }
        if ($name -cmatch '^base/assets/') {
            $stream = $entry.Open()
            $sha = [Security.Cryptography.SHA256]::Create()
            try { $digest = [BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-','').ToLowerInvariant() }
            finally { $stream.Dispose(); $sha.Dispose() }
            $assets.Add("$name | $($entry.Length) | $digest")
        }
        if ($name -cmatch '^base/lib/') { $native.Add("$name | $($entry.Length)") }
        if ($name -cmatch '^BUNDLE-METADATA/|^base/root/|^base/res/raw') { $roots.Add("$name | $($entry.Length)") }
    }
    foreach ($name in @('BundleConfig.pb','base/manifest/AndroidManifest.xml','base/dex/classes.dex','base/resources.pb')) {
        if (-not $seen.Contains($name)) { throw "STOP: Missing bundle entry: $name" }
    }
} finally { $zip.Dispose() }
# A report is not approval: binary manifest, DEX/dependency inventory and
# exact asset allowlist are reviewed before any subsequent signing operation.
$report = Join-Path $build 'held-v5-inventory.txt'
if (Test-Path -LiteralPath $report) { throw 'STOP: Inventory report already exists.' }
$inventory | Set-Content -LiteralPath $report -Encoding UTF8
Write-Host "AAB_ENTRIES=$($seen.Count) / DEX_FILES=$dex / EXPANDED_BYTES=$total"
Write-Host "ASSET_ENTRIES=$($assets.Count) / NATIVE_ENTRIES=$($native.Count)"
$assets | ForEach-Object { Write-Host $_ }
$native | ForEach-Object { Write-Host $_ }
$roots | ForEach-Object { Write-Host $_ }
$manifests = @(Get-ChildItem -LiteralPath (Join-Path $build 'intermediates') -Recurse -File -Filter AndroidManifest.xml |
    Where-Object { $_.FullName -match '\\merged_manifests?\\release\\' })
if ($manifests.Count -lt 1 -or $manifests.Count -gt 4) { throw 'STOP: Merged manifest locations need review.' }
$androidNs = 'http://schemas.android.com/apk/res/android'
foreach ($m in $manifests) {
    if ($m.Length -gt 262144) { throw 'STOP: Merged manifest too large.' }
    [xml]$xml = Get-Content -Raw -LiteralPath $m.FullName -Encoding UTF8
    $manifest = $xml.DocumentElement
    $app = $manifest.SelectSingleNode('application')
    $permissions = @($manifest.SelectNodes('uses-permission|uses-permission-sdk-23') | ForEach-Object { $_.GetAttribute('name',$androidNs) })
    if ($manifest.GetAttribute('package') -cne 'org.syriacplatform' -or
        $manifest.GetAttribute('versionCode',$androidNs) -cne '5' -or
        $manifest.GetAttribute('versionName',$androidNs) -cne '1.0-internal-library-ui' -or
        $null -eq $app -or $app.GetAttribute('allowBackup',$androidNs) -cne 'false' -or
        $app.GetAttribute('usesCleartextTraffic',$androidNs) -cne 'false' -or
        $app.GetAttribute('debuggable',$androidNs) -ceq 'true' -or
        $permissions -cnotcontains 'android.permission.INTERNET' -or
        $permissions -ccontains 'com.android.vending.BILLING') {
        throw 'STOP: Merged manifest identity or first-free library policy refused; preserve bundle.'
    }
    Write-Host "MERGED_MANIFEST=$($m.FullName)"
    Get-Content -LiteralPath $m.FullName -Encoding UTF8
}
$hash = (Get-FileHash -LiteralPath $aab.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
# Binary AST and DEX verification are performed in the same operator action.
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$audit = Join-Path $candidate 'tools\occasion-production\HeldRealAppV5Audit.java'
Assert-Parchment $stagedImage
Assert-Baseline
$proof = @(& $java $audit $aab.FullName $hash ([string]$aab.Length) $baseline $ParchmentSha256)
$auditExit = $LASTEXITCODE
$proof | ForEach-Object { Write-Host $_ }
if ($auditExit -ne 0 -or $proof -cnotcontains 'V5 BASELINE MATCH / SAME MANIFEST POLICY, DEPENDENCIES, NATIVE, RESOURCES AND PRIOR ASSETS / EXACT PARCHMENT ADDED') {
    throw 'STOP: V5 binary audit refused. Preserve outputs.'
}
$payload = @($proof | Where-Object { $_ -cmatch '^RETAINED_PAYLOAD_INVENTORY_SHA256=[a-f0-9]{64}$' })
if ($payload.Count -ne 1) { throw 'STOP: V5 payload receipt refused.' }
$receipt = Join-Path $build 'held-v5-review.json'
if (Test-Path -LiteralPath $receipt) { throw 'STOP: Prior build receipt exists.' }
[IO.File]::WriteAllText($receipt,(@{
    sourceCommit=$head; unsignedSha256=$hash; unsignedBytes=$aab.Length;
    inventorySha256=$payload[0].Split('=')[1]; parchmentSha256=$ParchmentSha256
} | ConvertTo-Json -Compress),[Text.UTF8Encoding]::new($false))
Write-Host "UNSIGNED_AAB_SHA256=$hash"
Write-Host "UNSIGNED_AAB_BYTES=$($aab.Length)"
Write-Host "UNSIGNED_AAB_PATH=$($aab.FullName)"
Write-Host "FULL_LOCAL_INVENTORY=$report"
Write-Host 'HELD REAL MADDONO V5 UNSIGNED INVENTORY READY / REVIEW BEFORE SIGNING / NOT UPLOADED'
Write-Host 'V1 THROUGH V4 PRESERVED / NO BUNDLED AUTHOR CONTENT OR COMMERCE ENABLED / NO PLAY WRITE / NO CLOUD CHANGE'
