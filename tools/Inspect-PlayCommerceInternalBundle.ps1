#Requires -Version 5.1
# Verify the retained unsigned isolated fixture artifact. No rebuild/sign/install/upload.
[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)]
    [ValidatePattern('^[0-9a-fA-F]{64}$')]
    [string]$ExpectedSha256
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$fixture = Join-Path $root 'platform\playStoreFixture'
$dir = Join-Path $fixture 'app\build\outputs\bundle\release'
$found = @(@('app-release.aab','app-release-unsigned.aab') | ForEach-Object {
    Join-Path $dir $_
} | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf })
if ($found.Count -ne 1) { throw 'Expected exactly one retained unsigned bundle.' }
$bundle = $found[0]
$actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $bundle).Hash.ToLowerInvariant()
if ($actual -cne $ExpectedSha256.ToLowerInvariant()) { throw 'Retained AAB SHA256 mismatch. Stop.' }
Write-Host "PLAY INTERNAL RETAINED SHA256 OK: $actual"

# The official standalone Google bundletool artifact. Independently published
# matching SHA256 values: ScoopInstaller/Main bucket/bundletool.json and
# MixinNetwork/android-app verify-mixin-apk.sh for 1.18.3. Never execute a
# changed or unverified download; do not silently replace a cached mismatch.
$toolVersion = '1.18.3'
$toolHash = 'a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29'
$toolDir = Join-Path $fixture 'app\build\inspection-tools'
$jar = Join-Path $toolDir "bundletool-all-$toolVersion.jar"
if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) {
    New-Item -ItemType Directory -Path $toolDir -Force | Out-Null
    $tmp = "$jar.$([Guid]::NewGuid().ToString('N')).tmp"
    try {
        Invoke-WebRequest -UseBasicParsing -Uri "https://github.com/google/bundletool/releases/download/$toolVersion/bundletool-all-$toolVersion.jar" -OutFile $tmp
        if ((Get-FileHash -Algorithm SHA256 -LiteralPath $tmp).Hash.ToLowerInvariant() -cne $toolHash) {
            throw 'Downloaded bundletool fails the pinned digest.'
        }
        Move-Item -LiteralPath $tmp -Destination $jar
    } finally {
        if (Test-Path -LiteralPath $tmp -PathType Leaf) { Remove-Item -LiteralPath $tmp -Force }
    }
}
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $jar).Hash.ToLowerInvariant() -cne $toolHash) {
    throw 'Cached bundletool fails the pinned digest. No execution.'
}
Write-Host "PLAY INTERNAL BUNDLETOOL $toolVersion SHA256 OK"

$java = $null
$javaCandidates = @()
if ($env:JAVA_HOME) { $javaCandidates += (Join-Path $env:JAVA_HOME 'bin\java.exe') }
if ($env:ProgramFiles) {
    $javaCandidates += (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr\bin\java.exe')
}
$command = Get-Command java.exe -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
if ($null -ne $command) { $javaCandidates += $command.Source }
$java = $javaCandidates | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
if (-not $java) { throw 'Java missing. Set JAVA_HOME to the JDK used by Android Studio.' }

& $java -jar $jar validate "--bundle=$bundle"
if ($LASTEXITCODE -ne 0) { throw 'bundletool validate failed.' }
Write-Host 'PLAY INTERNAL BUNDLETOOL VALIDATE OK'
$xmlLines = @(& $java -jar $jar dump manifest "--bundle=$bundle" '--module=base')
if ($LASTEXITCODE -ne 0) { throw 'bundletool dump manifest failed.' }
$xmlText = $xmlLines -join [Environment]::NewLine
if ($xmlText.Length -gt 262144) { throw 'Unexpected manifest size.' }
$settings = New-Object System.Xml.XmlReaderSettings
$settings.DtdProcessing = [System.Xml.DtdProcessing]::Prohibit
$settings.XmlResolver = $null
$reader = [System.Xml.XmlReader]::Create((New-Object System.IO.StringReader($xmlText)), $settings)
$doc = New-Object System.Xml.XmlDocument
$doc.XmlResolver = $null
try { $doc.Load($reader) } finally { $reader.Dispose() }
$android = 'http://schemas.android.com/apk/res/android'
$manifest = $doc.DocumentElement
$app = $doc.SelectSingleNode('/manifest/application')
$sdk = $doc.SelectSingleNode('/manifest/uses-sdk')
if ($null -eq $app -or $null -eq $sdk -or $manifest.Name -cne 'manifest') { throw 'Missing actual manifest application or SDK.' }
if ($manifest.GetAttribute('package') -cne 'org.syriacplatform.commerce.fixture' -or
    $manifest.GetAttribute('versionCode', $android) -cne '4' -or
    $manifest.GetAttribute('versionName', $android) -cne '1.3-internal' -or
    $sdk.GetAttribute('minSdkVersion', $android) -cne '26' -or
    $sdk.GetAttribute('targetSdkVersion', $android) -cne '36' -or
    $manifest.GetAttribute('sharedUserId', $android) -ne '') {
    throw 'Actual manifest identity/version/SDK/shared user mismatch.'
}
if ($app.GetAttribute('allowBackup', $android) -cne 'false' -or
    $app.GetAttribute('usesCleartextTraffic', $android) -cne 'false' -or
    $app.GetAttribute('debuggable', $android) -cnotin @('', 'false') -or
    $app.GetAttribute('testOnly', $android) -cnotin @('', 'false')) {
    throw 'Actual manifest is not the expected non-debug/no-backup installable release.'
}
Write-Host 'PLAY INTERNAL MANIFEST ID / VERSION 4 / TARGET 36 / NONDEBUG / NO BACKUP OK'
$permissions = @($doc.SelectNodes('/manifest/*[starts-with(local-name(), "uses-permission")]') |
    ForEach-Object { $_.GetAttribute('name', $android) } | Sort-Object -Unique)
foreach ($permission in $permissions) { Write-Host "PLAY INTERNAL PERMISSION: $permission" }
$allowed = @('com.android.vending.BILLING', 'com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE',
    'android.permission.ACCESS_NETWORK_STATE', 'android.permission.INTERNET', 'org.syriacplatform.commerce.fixture.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION')
if ($permissions -cnotcontains 'com.android.vending.BILLING' -or
    $permissions -cnotcontains 'android.permission.INTERNET' -or
    @($permissions | Where-Object { $_ -cnotin $allowed }).Count -ne 0) {
    throw 'Missing billing/HTTPS permission or unreviewed permission. Stop.'
}
Write-Host 'PLAY INTERNAL BILLING / INTERNET / CLEARTEXT DISABLED / EXPECTED PERMISSIONS OK'
$manager = New-Object System.Xml.XmlNamespaceManager($doc.NameTable)
$manager.AddNamespace('android', $android)
# Report actual merged components before enforcing fixture isolation.
$components = @($doc.SelectNodes('/manifest/application/*[self::activity or self::activity-alias or self::service or self::receiver or self::provider]'))
Write-Host "PLAY INTERNAL APPLICATION PERMISSION: '$($app.GetAttribute('permission', $android))'"
foreach ($component in $components) {
    $name = $component.GetAttribute('name', $android)
    $declaredExport = $component.GetAttribute('exported', $android)
    $componentPermission = $component.GetAttribute('permission', $android)
    $readPermission = $component.GetAttribute('readPermission', $android)
    $writePermission = $component.GetAttribute('writePermission', $android)
    $targetActivity = $component.GetAttribute('targetActivity', $android)
    Write-Host "PLAY INTERNAL COMPONENT: type=$($component.LocalName); name='$name'; exported='$declaredExport'; permission='$componentPermission'; readPermission='$readPermission'; writePermission='$writePermission'; targetActivity='$targetActivity'"
    foreach ($filter in $component.SelectNodes('intent-filter')) {
        $actions = @($filter.SelectNodes('action') | ForEach-Object { $_.GetAttribute('name', $android) })
        $categories = @($filter.SelectNodes('category') | ForEach-Object { $_.GetAttribute('name', $android) })
        Write-Host "PLAY INTERNAL COMPONENT FILTER: name='$name'; actions='$($actions -join ',')'; categories='$($categories -join ',')'"
    }
}
if (@($components | Where-Object { $_.GetAttribute('name', $android) -ceq 'androidx.profileinstaller.ProfileInstallReceiver' }).Count -ne 0) {
    throw 'External profiling receiver remains in actual manifest. Stop.'
}
Write-Host 'PLAY INTERNAL EXTERNAL PROFILING RECEIVER ABSENT OK'
# All components must declare their visibility explicitly. Reject unknown defaults.
if (@($components | Where-Object { $_.GetAttribute('exported', $android) -cnotin @('true', 'false') }).Count -ne 0) {
    throw 'Missing or invalid explicit exported attribute. Stop.'
}
$exported = @($components |
    Where-Object {
        $_.GetAttribute('exported', $android) -ceq 'true' -or
        ($_.GetAttribute('exported', $android) -ceq '' -and $null -ne $_.SelectSingleNode('intent-filter'))
    })
Write-Host "PLAY INTERNAL EXPORTED CANDIDATES: $($exported.Count)"
foreach ($candidate in $exported) {
    Write-Host "PLAY INTERNAL EXPORTED CANDIDATE: $($candidate.LocalName) '$($candidate.GetAttribute('name', $android))'"
}
if ($exported.Count -ne 1 -or $exported[0].LocalName -cne 'activity' -or
    $exported[0].GetAttribute('name', $android) -cnotin @('org.syriacplatform.commerce.fixture.InternalFixtureActivity','.InternalFixtureActivity') -or
    $exported[0].GetAttribute('exported', $android) -cne 'true' -or
    $null -eq $exported[0].SelectSingleNode('intent-filter[action/@android:name="android.intent.action.MAIN" and category/@android:name="android.intent.category.LAUNCHER"]', $manager)) {
    throw 'Unexpected exported or missing launcher component.'
}
Write-Host 'PLAY INTERNAL ONLY EXPECTED EXPORTED LAUNCHER OK'
$final = (Get-FileHash -Algorithm SHA256 -LiteralPath $bundle).Hash.ToLowerInvariant()
if ($final -cne $actual) { throw 'AAB changed during inspection.' }
Write-Host 'PLAY INTERNAL EXACT UNSIGNED AAB INSPECTED / NOT SIGNED / NOT UPLOADED'

