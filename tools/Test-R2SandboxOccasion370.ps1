#Requires -Version 5.1
# Read-only R2 transport + isolated host installation of one approved candidate.
# No R2 write/delete, APK install, DNS change, or credential/grant persistence.
[CmdletBinding()]
param([Parameter(Mandatory = $true)][string]$Endpoint)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'R2SandboxSigV4.ps1')
Assert-R2SandboxSigV4SelfTest
if ($Endpoint -cnotmatch '^https://[a-f0-9]{32}\.r2\.cloudflarestorage\.com/?$') {
    throw 'Use only the HTTPS account S3 API endpoint, without a bucket or query.'
}

$root = Split-Path -Parent $PSScriptRoot
$platform = Join-Path $root 'platform'
$gradle = Join-Path $platform 'gradlew.bat'
$anchor = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'R2SandboxOccasion370.json') -Encoding UTF8 -Raw | ConvertFrom-Json
if ($anchor.occasionId -ne 370 -or $anchor.packageId -cne 'org.syriacplatform.preview.occasion370' -or
    $anchor.archiveSha256 -cnotmatch '^sha256:[0-9a-f]{64}$' -or
    $anchor.contentVersion -cnotmatch '^sha256:[0-9a-f]{64}$' -or
    $anchor.candidateRunId -cnotmatch '^[0-9a-f]{32}$' -or
    $anchor.objectKey -cne "occasion-370-$($anchor.archiveSha256.Substring(7)).zip") {
    throw 'Unexpected approved sandbox anchor.'
}
$expectedHash = $anchor.archiveSha256.Substring(7)
[long]$expectedLength = $anchor.downloadSizeBytes
if ($expectedLength -le 0 -or $expectedLength -gt 300MB) { throw 'Unexpected archive size.' }
$candidateRoot = Join-Path $root "buildtools\build\sandbox-candidates\$($anchor.candidateRunId)"
$catalogPath = Join-Path $candidateRoot 'validated\candidate-catalog.json'
$manifestPath = Join-Path $candidateRoot 'package\manifest.json'
foreach ($required in @($gradle, $catalogPath, $manifestPath)) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) { throw "Missing local candidate metadata: $required" }
}
$catalog = Get-Content -LiteralPath $catalogPath -Encoding UTF8 -Raw | ConvertFrom-Json
$entries = @($catalog.entries)
if ($catalog.channel -cne 'SANDBOX' -or $catalog.catalogSequence -ne 1 -or $entries.Count -ne 1) {
    throw 'Local candidate catalog is not the approved sandbox catalog.'
}
$entry = $entries[0]
if ($entry.revision.occasionId -ne $anchor.occasionId -or $entry.revision.packageId -cne $anchor.packageId -or
    $entry.revision.contentVersion -cne $anchor.contentVersion -or
    $entry.artifact.archiveSha256 -cne $anchor.archiveSha256 -or
    $entry.artifact.downloadSizeBytes -ne $expectedLength -or
    $entry.artifact.installedSizeBytes -ne $anchor.installedSizeBytes -or
    $entry.accessType -cne 'FREE' -or $entry.availability -cne 'AVAILABLE') {
    throw 'Local metadata does not match the approved exact object.'
}

$runId = [guid]::NewGuid().ToString('N')
$runRoot = Join-Path $root "buildtools\build\sandbox-downloads\$runId"
New-Item -ItemType Directory -Path $runRoot -ErrorAction Stop | Out-Null
$part = Join-Path $runRoot 'downloaded.zip.part'
$archive = Join-Path $runRoot 'downloaded.zip'
$hostName = ([Uri]$Endpoint).Host
$path = "/syriacplatform-sandbox/$($anchor.objectKey)"
Write-Host "R2 REAL DOWNLOAD RUN: $runId"
Write-Host "R2 APPROVED OBJECT: $($anchor.objectKey)"

Add-Type -AssemblyName System.Net.Http
$phase = 'SETUP'
$handler = $client = $response = $stream = $output = $cts = $accessSecure = $secretSecure = $access = $secret = $signedUri = $null
try {
    $handler = [System.Net.Http.HttpClientHandler]::new()
    $handler.AllowAutoRedirect = $false
    $handler.UseCookies = $false
    $client = [System.Net.Http.HttpClient]::new($handler)
    $client.Timeout = [TimeSpan]::FromSeconds(30)

    $phase = 'UNSIGNED GET'
    $response = $client.GetAsync([Uri]"https://$hostName$path",
        [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead).GetAwaiter().GetResult()
    $status = [int]$response.StatusCode
    $response.Dispose(); $response = $null
    if ($status -notin @(400, 401, 403)) {
        Write-Host "R2 REAL UNEXPECTED UNSIGNED STATUS: HTTP $status"
        throw 'Unsigned request not explicitly refused.'
    }
    Write-Host "R2 REAL UNSIGNED REJECTED: HTTP $status"

    $phase = 'LOCAL CREDENTIAL INPUT'
    $accessSecure = Read-Host 'R2 Access Key ID (hidden)' -AsSecureString
    $secretSecure = Read-Host 'R2 Secret Access Key (hidden)' -AsSecureString
    $access = [System.Net.NetworkCredential]::new('', $accessSecure).Password.Trim()
    $secret = [System.Net.NetworkCredential]::new('', $secretSecure).Password.Trim()
    if ($access -cnotmatch '^[A-Za-z0-9]{32}$' -or $secret -cnotmatch '^[A-Za-z0-9]{64}$') {
        throw 'Unexpected R2 S3 credential format.'
    }
    $phase = 'AUTHORIZED GET'
    $signedUri = New-SignedGetUri $hostName $path 'auto' $access $secret ([DateTime]::UtcNow) 300
    $access = $secret = $null
    $accessSecure.Dispose(); $accessSecure = $null
    $secretSecure.Dispose(); $secretSecure = $null
    $cts = [System.Threading.CancellationTokenSource]::new([TimeSpan]::FromSeconds(300))
    $response = $client.GetAsync([Uri]$signedUri,
        [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead, $cts.Token).GetAwaiter().GetResult()
    $status = [int]$response.StatusCode
    if ($status -ne 200) {
        Write-Host "R2 REAL UNEXPECTED AUTHORIZED STATUS: HTTP $status"
        throw 'Authorized GET failed.'
    }
    $declared = $response.Content.Headers.ContentLength
    if ($null -ne $declared -and $declared -ne $expectedLength) { throw 'Unexpected Content-Length.' }
    if ($response.Content.Headers.ContentEncoding.Count -ne 0) { throw 'Unexpected content encoding.' }

    $phase = 'BOUNDED DOWNLOAD'
    $stream = $response.Content.ReadAsStreamAsync().GetAwaiter().GetResult()
    $output = [System.IO.FileStream]::new($part, [System.IO.FileMode]::CreateNew,
        [System.IO.FileAccess]::Write, [System.IO.FileShare]::None)
    $buffer = [byte[]]::new(65536)
    [long]$remaining = $expectedLength
    while ($remaining -gt 0) {
        $requested = [int][Math]::Min($remaining, [long]$buffer.Length)
        $n = $stream.ReadAsync($buffer, 0, $requested, $cts.Token).GetAwaiter().GetResult()
        if ($n -le 0 -or $n -gt $requested) { throw 'Short or invalid transfer.' }
        $output.Write($buffer, 0, $n)
        $remaining -= $n
    }
    if ($stream.ReadAsync($buffer, 0, 1, $cts.Token).GetAwaiter().GetResult() -ne 0) {
        throw 'Transfer exceeds approved archive length.'
    }
    $output.Flush($true)
    $output.Dispose(); $output = $null
    $stream.Dispose(); $stream = $null
    $response.Dispose(); $response = $null

    $phase = 'EXACT FILE VERIFICATION'
    $actualSize = (Get-Item -LiteralPath $part).Length
    $actualHash = (Get-FileHash -LiteralPath $part -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actualHash -cne $expectedHash -or $actualSize -ne $expectedLength) {
        throw 'Download does not match the approved exact artifact.'
    }
    [System.IO.File]::Move($part, $archive)
    Write-Host "R2 REAL AUTHORIZED GET OK: HTTP 200; bytes=$actualSize; SHA256=$actualHash"
} catch {
    # Never print raw exceptions, credential values or signed URI query strings.
    throw "R2 REAL DOWNLOAD FAILED at $phase. No signed URL or raw diagnostic printed."
} finally {
    $access = $secret = $signedUri = $null
    if ($null -ne $accessSecure) { $accessSecure.Dispose() }
    if ($null -ne $secretSecure) { $secretSecure.Dispose() }
    if ($null -ne $output) { $output.Dispose() }
    if ($null -ne $stream) { $stream.Dispose() }
    if ($null -ne $response) { $response.Dispose() }
    if ($null -ne $cts) { $cts.Dispose() }
    if ($null -ne $client) { $client.Dispose() }
    elseif ($null -ne $handler) { $handler.Dispose() }
}

# Gradle receives only a non-secret local run ID. The host verifier uses
# the newly downloaded ZIP, never the local archive used for the upload.
Write-Host "R2 REAL DOWNLOADED ZIP: $archive"
Push-Location $platform
try {
    & $gradle ':shared:testAndroidHostTest' "-PsandboxDownloadedRunId=$runId" '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'Downloaded archive host verification failed. Retained file was not deleted.' }
} finally { Pop-Location }
Write-Host 'R2 REAL DOWNLOAD AND HOST INSTALL TEST COMPLETE' -ForegroundColor Green
