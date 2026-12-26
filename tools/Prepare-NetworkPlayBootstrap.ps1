#Requires -Version 5.1
# Build, inspect and sign ONLY the first internal registration bundle.
# Existing Debug APK, previous fixtures and cloud services are untouched.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$platform=Join-Path $root 'platform'
$fixture=Join-Path $platform 'networkPlayBootstrap'
$dir=Join-Path $fixture 'app\build\outputs\bundle\release'
$destination=Join-Path $dir 'network-registration-v1-signed.aab'
if(Test-Path -LiteralPath $destination){throw "Retain existing signed registration bundle: $destination"}
$sdk=Join-Path $env:LOCALAPPDATA 'Android\Sdk'
if(-not (Test-Path -LiteralPath $sdk -PathType Container)){throw 'Android SDK missing.'}
function Get-Sha256([string]$path){
    (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()
}
$keyDir=Join-Path $env:LOCALAPPDATA 'SyriacPlatform\PlayCommerceFixtureUpload'
$key=Join-Path $keyDir 'commerce-fixture-upload.p12'
$cert=Join-Path $keyDir 'commerce-fixture-upload.cer'
$certHash='b3c193051c7e9ed441e5007a455fd95a96c93b3f08949b3753679979cc0500cc'
$jar=Join-Path $platform 'playStoreFixture\app\build\inspection-tools\bundletool-all-1.18.3.jar'
$jarHash='a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29'
$verifier=Join-Path $PSScriptRoot 'play-commerce-proof\network-library\bootstrap\VerifyFixtureSignature.java'
foreach($file in @($key,$cert,$jar,$verifier)){
    if(-not (Test-Path -LiteralPath $file -PathType Leaf)){throw "Required existing file missing: $file"}
}
if((Get-Sha256 $cert) -cne $certHash -or (Get-Sha256 $jar) -cne $jarHash){throw 'Test certificate or bundletool digest mismatch.'}
$jdkCandidates=@()
if($env:JAVA_HOME){$jdkCandidates+=$env:JAVA_HOME}
if($env:ProgramFiles){$jdkCandidates+=(Join-Path $env:ProgramFiles 'Android\Android Studio\jbr')}
$jdk=$jdkCandidates | Where-Object {
    (Test-Path -LiteralPath (Join-Path $_ 'bin\java.exe') -PathType Leaf) -and
    (Test-Path -LiteralPath (Join-Path $_ 'bin\jarsigner.exe') -PathType Leaf)
} | Select-Object -First 1
if(-not $jdk){throw 'Set JAVA_HOME to the Android Studio JDK.'}
$java=Join-Path $jdk 'bin\java.exe'
$jarsigner=Join-Path $jdk 'bin\jarsigner.exe'
$oldJava=$env:JAVA_HOME
$oldSdk=$env:ANDROID_HOME
try {
    $env:JAVA_HOME=$jdk
    $env:ANDROID_HOME=$sdk
    & (Join-Path $platform 'gradlew.bat') '-p' $fixture ':app:bundleRelease' '-PnetworkPlayBootstrap=true' '--no-build-cache' '--no-configuration-cache' '--console=plain'
    if($LASTEXITCODE -ne 0){throw 'Registration bundle build failed.'}
} finally {
    $env:JAVA_HOME=$oldJava
    $env:ANDROID_HOME=$oldSdk
}
$found=@(@('app-release.aab','app-release-unsigned.aab') | ForEach-Object {Join-Path $dir $_} | Where-Object {Test-Path -LiteralPath $_ -PathType Leaf})
if($found.Count -ne 1){throw 'Expected one unsigned registration bundle.'}
$bundle=$found[0]
$unsignedHash=Get-Sha256 $bundle
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead($bundle)
try {
    $paths=@($zip.Entries | ForEach-Object FullName)
    if($paths -cnotcontains 'BundleConfig.pb' -or $paths -cnotcontains 'base/manifest/AndroidManifest.xml' -or
        $paths -cnotcontains 'base/dex/classes.dex' -or
        @($paths | Where-Object {
            $_ -cnotmatch '^(base/|BUNDLE-METADATA/|META-INF/|BundleConfig\.pb$)' -or
            $_ -cmatch '^base/assets/|^base/lib/|^META-INF/[^/]+\.(SF|RSA|DSA|EC)$'
        }).Count -ne 0){throw 'Unexpected bundle entries, assets, native libraries or existing signature.'}
} finally {$zip.Dispose()}
& $java '-jar' $jar 'validate' "--bundle=$bundle"
if($LASTEXITCODE -ne 0){throw 'Unsigned bundletool validation failed.'}
$xmlLines=@(& $java '-jar' $jar 'dump' 'manifest' "--bundle=$bundle" '--module=base')
if($LASTEXITCODE -ne 0){throw 'Manifest dump failed.'}
$xmlText=$xmlLines -join [Environment]::NewLine
if($xmlText.Length -gt 262144){throw 'Unexpected manifest size.'}
$settings=New-Object System.Xml.XmlReaderSettings
$settings.DtdProcessing=[System.Xml.DtdProcessing]::Prohibit
$settings.XmlResolver=$null
$reader=[System.Xml.XmlReader]::Create((New-Object System.IO.StringReader($xmlText)),$settings)
$doc=New-Object System.Xml.XmlDocument
$doc.XmlResolver=$null
try {$doc.Load($reader)} finally {$reader.Dispose()}
$ns='http://schemas.android.com/apk/res/android'
$manifest=$doc.DocumentElement
$app=$doc.SelectSingleNode('/manifest/application')
$usesSdk=$doc.SelectSingleNode('/manifest/uses-sdk')
if($null -eq $app -or $null -eq $usesSdk -or
    $manifest.GetAttribute('package') -cne 'org.syriacplatform.sandbox.commerce' -or
    $manifest.GetAttribute('versionCode',$ns) -cne '1' -or
    $manifest.GetAttribute('versionName',$ns) -cne '1.0-registration' -or
    $usesSdk.GetAttribute('minSdkVersion',$ns) -cne '26' -or $usesSdk.GetAttribute('targetSdkVersion',$ns) -cne '36' -or
    $manifest.GetAttribute('sharedUserId',$ns) -ne '' -or
    $app.GetAttribute('debuggable',$ns) -cnotin @('','false') -or
    $app.GetAttribute('testOnly',$ns) -cnotin @('','false') -or
    $app.GetAttribute('allowBackup',$ns) -cne 'false' -or
    $app.GetAttribute('usesCleartextTraffic',$ns) -cne 'false'){throw 'Registration bundle identity or release flags mismatch.'}
$allowed=@('com.android.vending.BILLING','com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE',
    'android.permission.ACCESS_NETWORK_STATE','android.permission.INTERNET',
    'org.syriacplatform.sandbox.commerce.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION')
$permissions=@($doc.SelectNodes('/manifest/*[starts-with(local-name(), "uses-permission")]') |
    ForEach-Object {$_.GetAttribute('name',$ns)})
if($permissions -cnotcontains 'com.android.vending.BILLING' -or
    @($permissions | Where-Object {$_ -cnotin $allowed}).Count -ne 0){throw 'Unexpected permissions.'}
$components=@($doc.SelectNodes('/manifest/application/*[self::activity or self::activity-alias or self::service or self::receiver or self::provider]'))
$exported=@($components | Where-Object {$_.GetAttribute('exported',$ns) -ceq 'true'})
if($exported.Count -ne 1 -or $exported[0].LocalName -cne 'activity' -or
    $exported[0].GetAttribute('name',$ns) -cnotin @('.RegistrationActivity','org.syriacplatform.sandbox.commerce.RegistrationActivity') -or
    @($components | Where-Object {$_.GetAttribute('exported',$ns) -cnotin @('true','false')}).Count -ne 0){
    throw 'Unexpected exported registration component.'
}
Write-Host 'NETWORK REGISTRATION AAB VERIFIED / NONDEBUG / NO ASSETS'
if((Get-Sha256 $bundle) -cne $unsignedHash -or (Get-Sha256 $cert) -cne $certHash -or (Get-Sha256 $jar) -cne $jarHash){throw 'Inspected files changed.'}
Write-Host 'Use the existing dedicated commerce TEST upload keystore password at the jarsigner prompt. Never send it in chat.'
$pending=Join-Path $dir ('pending-'+[Guid]::NewGuid().ToString('N')+'.aab')
try {
    & $jarsigner '-keystore' $key '-storetype' 'PKCS12' '-sigfile' 'COMMERCF' '-sigalg' 'SHA256withRSA' '-digestalg' 'SHA-256' '-signedjar' $pending $bundle 'commercefixtureupload'
    if($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $pending -PathType Leaf)){throw 'Signing failed.'}
    $signedHash=Get-Sha256 $pending
    & $java $verifier $bundle $pending $cert $certHash
    if($LASTEXITCODE -ne 0){throw 'Signature and payload verification failed.'}
    & $java '-jar' $jar 'validate' "--bundle=$pending"
    if($LASTEXITCODE -ne 0){throw 'Signed bundletool validation failed.'}
    if((Get-Sha256 $bundle) -cne $unsignedHash -or (Get-Sha256 $pending) -cne $signedHash){throw 'Bundle changed during verification.'}
    [IO.File]::Move($pending,$destination)
    Write-Host "NETWORK REGISTRATION SIGNED SHA256: $signedHash"
    Write-Host "NETWORK REGISTRATION SIGNED AAB: $destination"
    Write-Host 'INTERNAL TESTING ONLY / NOT UPLOADED / NO PURCHASE'
} finally {
    if(Test-Path -LiteralPath $pending){Remove-Item -LiteralPath $pending -Force}
}
