#Requires -Version 5.1
# Author-only live Worker smoke test. No secret/grant persistence or R2 write.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$WorkerEndpoint,
    [Parameter(Mandatory = $true)][string]$R2Endpoint,
    [Parameter(Mandatory = $true)][System.Security.SecureString]$OperatorToken
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if ($WorkerEndpoint -cnotmatch '^https://syriacplatform-sandbox-grants\.[a-z0-9-]+\.workers\.dev/?$') {
    throw 'Use the intended HTTPS sandbox Worker base URL only.'
}
if ($R2Endpoint -cnotmatch '^https://[a-f0-9]{32}\.r2\.cloudflarestorage\.com/?$') {
    throw 'Use the intended HTTPS R2 account S3 endpoint only.'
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

$workerUri = $WorkerEndpoint.TrimEnd('/') + '/v1/download-grants'
$hostName = ([Uri]$R2Endpoint).Host
$path = "/syriacplatform-sandbox/$($anchor.objectKey)"
$target = [ordered]@{
    channel = 'SANDBOX'
    catalogSequence = 2
    revision = [ordered]@{
        packageId = $anchor.packageId
        occasionId = 370
        contentVersion = $anchor.contentVersion
    }
    entitlementId = 'sandbox-preview-370'
    releaseNumber = 1
    archiveSha256 = $anchor.archiveSha256
}
$body = @{ schemaVersion = 1; target = $target } | ConvertTo-Json -Depth 6 -Compress
Add-Type -AssemblyName System.Net.Http

# Never write request/response bodies, URLs or auth headers to the console.
# Bounded response stream and timeout; the caller checks every status.
function Invoke-WorkerPost {
    param([System.Net.Http.HttpClient]$Client, [string]$Body, [string]$Token, [switch]$ReportStatus)
    $request = $response = $stream = $cts = $null
    try {
        $cts = [System.Threading.CancellationTokenSource]::new([TimeSpan]::FromSeconds(30))
        $request = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::Post, [Uri]$workerUri)
        $request.Content = [System.Net.Http.StringContent]::new($Body, [Text.Encoding]::UTF8, 'application/json')
        if (-not [string]::IsNullOrEmpty($Token)) {
            $request.Headers.Authorization = [System.Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $Token)
        }
        $response = $Client.SendAsync($request, [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead, $cts.Token).GetAwaiter().GetResult()
        $status = [int]$response.StatusCode
        if ($ReportStatus) { Write-Host "R2 WORKER AUTHORIZED RESPONSE: HTTP $status" }
        if ($null -eq $response.Headers.CacheControl -or -not $response.Headers.CacheControl.NoStore) {
            throw 'Missing no-store response policy.'
        }
        if ($null -eq $response.Content.Headers.ContentType -or $response.Content.Headers.ContentType.MediaType -cne 'application/json' -or
            $response.Content.Headers.ContentEncoding.Count -ne 0) {
            throw 'Unexpected response media or encoding.'
        }
        $declared = $response.Content.Headers.ContentLength
        if ($null -ne $declared -and $declared -gt 8192) { throw 'Oversized grant response.' }
        $stream = $response.Content.ReadAsStreamAsync().GetAwaiter().GetResult()
        $buffer = [byte[]]::new(8193)
        $read = 0
        while ($read -lt $buffer.Length) {
            $n = $stream.ReadAsync($buffer, $read, $buffer.Length - $read, $cts.Token).GetAwaiter().GetResult()
            if ($n -eq 0) { break }
            $read += $n
        }
        if ($read -le 0 -or $read -gt 8192) { throw 'Invalid grant response length.' }
        $decoded = [System.Text.UTF8Encoding]::new($false, $true).GetString($buffer, 0, $read) | ConvertFrom-Json
        return [pscustomobject]@{ Status = $status; Data = $decoded }
    } finally {
        if ($null -ne $stream) { $stream.Dispose() }
        if ($null -ne $response) { $response.Dispose() }
        if ($null -ne $request) { $request.Dispose() }
        if ($null -ne $cts) { $cts.Dispose() }
    }
}

function Assert-WorkerRefusal {
    param($Reply, [int]$Status, [string]$Code)
    if ($Reply.Status -ne $Status -or $Reply.Data.schemaVersion -ne 1 -or
        $Reply.Data.error -cne $Code -or @($Reply.Data.PSObject.Properties).Count -ne 2) {
        throw 'Unexpected Worker refusal.'
    }
}
function Get-GetStatus {
    param([System.Net.Http.HttpClient]$Client, [string]$Url)
    $res = $null
    try {
        $res = $Client.GetAsync([Uri]$Url, [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead).GetAwaiter().GetResult()
        return [int]$res.StatusCode
    } finally {
        if ($null -ne $res) { $res.Dispose() }
    }
}

$phase = 'SETUP'
$handler = $client = $response = $stream = $output = $cts = $token = $wrongToken = $reply = $grant = $signedUri = $tamperedUri = $null
try {
    $handler = [System.Net.Http.HttpClientHandler]::new()
    $handler.AllowAutoRedirect = $false
    $handler.UseCookies = $false
    $client = [System.Net.Http.HttpClient]::new($handler)
    $client.Timeout = [TimeSpan]::FromSeconds(30)
    $token = [System.Net.NetworkCredential]::new('', $OperatorToken).Password
    if ($token -cnotmatch '^[a-f0-9]{64}$') { throw 'Invalid local operator token format.' }

    $phase = 'UNAUTHORIZED'
    $reply = Invoke-WorkerPost $client $body ''
    Assert-WorkerRefusal $reply 401 'UNAUTHORIZED'
    $wrongToken = $(if ($token[0] -ceq '0') { '1' } else { '0' }) + $token.Substring(1)
    $reply = Invoke-WorkerPost $client $body $wrongToken
    Assert-WorkerRefusal $reply 401 'UNAUTHORIZED'
    $wrongToken = $null
    Write-Host 'R2 WORKER MISSING / WRONG TOKEN REJECTED: HTTP 401'

    $phase = 'WRONG TARGET'
    $bad = $body | ConvertFrom-Json
    $bad.target.revision.occasionId = 379
    $reply = Invoke-WorkerPost $client ($bad | ConvertTo-Json -Compress -Depth 6) $token
    Assert-WorkerRefusal $reply 403 'TARGET_NOT_ALLOWED'
    $bad = $body | ConvertFrom-Json
    $bad.target.catalogSequence = 1
    $reply = Invoke-WorkerPost $client ($bad | ConvertTo-Json -Compress -Depth 6) $token
    Assert-WorkerRefusal $reply 403 'TARGET_NOT_ALLOWED'
    $bad = $body | ConvertFrom-Json
    $bad.target.channel = 'PRODUCTION'
    $reply = Invoke-WorkerPost $client ($bad | ConvertTo-Json -Compress -Depth 6) $token
    Assert-WorkerRefusal $reply 403 'TARGET_NOT_ALLOWED'
    Write-Host 'R2 WORKER WRONG OCCASION / STALE / PRODUCTION REJECTED: HTTP 403'

    $phase = 'UNSIGNED GET'
    $status = Get-GetStatus $client "https://$hostName$path"
    if ($status -notin @(400, 401, 403)) { throw 'Unsigned R2 GET not explicitly refused.' }
    Write-Host "R2 WORKER PRIVATE OBJECT REJECTED UNSIGNED GET: HTTP $status"

    $phase = 'EXACT WORKER GRANT HTTP/JSON'
    $reply = Invoke-WorkerPost $client $body $token -ReportStatus
    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    $token = $null
    $grant = $reply.Data

    $phase = 'GRANT HTTP STATUS'
    if ($reply.Status -ne 200) { throw 'Worker did not issue a grant.' }
    $phase = 'GRANT ROOT SCHEMA'
    if ($grant.schemaVersion -ne 1 -or
        @($grant.PSObject.Properties | ForEach-Object { $_.Name }).Count -ne 5 -or
        $grant.expiresInSeconds -ne 300) { throw 'Unexpected grant schema or TTL.' }
    $phase = 'GRANT TARGET SCHEMA'
    if (@($grant.target.PSObject.Properties | ForEach-Object { $_.Name }).Count -ne 6 -or
        @($grant.target.revision.PSObject.Properties | ForEach-Object { $_.Name }).Count -ne 3) {
        throw 'Unexpected target schema.'
    }
    $phase = 'GRANT TARGET IDENTITY'
    if ($grant.target.channel -cne 'SANDBOX' -or $grant.target.catalogSequence -ne 2 -or
        $grant.target.revision.occasionId -ne 370 -or
        $grant.target.revision.packageId -cne $anchor.packageId -or
        $grant.target.revision.contentVersion -cne $anchor.contentVersion -or
        $grant.target.entitlementId -cne 'sandbox-preview-370' -or $grant.target.releaseNumber -ne 1 -or
        $grant.target.archiveSha256 -cne $anchor.archiveSha256) { throw 'Unexpected grant target.' }
    Write-Host 'R2 WORKER GRANT TARGET / TTL METADATA OK'

    $phase = 'GRANT URI EXACT PREFIX'
    $signedUri = [string]$grant.url
    # Explicit delimiters prevent ambiguous interpolation adjacent to '?'.
    $expectedBase = "https://${hostName}${path}"
    $expectedPrefix = $expectedBase + '?'
    if ($signedUri.Length -gt 4096 -or -not $signedUri.StartsWith($expectedPrefix, [StringComparison]::Ordinal)) {
        throw 'Grant is not for the approved exact R2 endpoint and object.'
    }
    $phase = 'GRANT URI PARSED COMPONENTS'
    $uri = [Uri]$signedUri
    if ($uri.Scheme -cne 'https' -or $uri.Host -cne $hostName -or -not $uri.IsDefaultPort -or
        $uri.AbsolutePath -cne $path -or $uri.UserInfo -or $uri.Fragment) { throw 'Grant URI rejected.' }

    $phase = 'GRANT RAW SIGV4 QUERY'
    $queryPattern = '^\?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=[0-9a-f]{32}%2F([0-9]{8})%2Fauto%2Fs3%2Faws4_request&X-Amz-Date=([0-9]{8}T[0-9]{6}Z)&X-Amz-Expires=300&X-Amz-SignedHeaders=host&X-Amz-Signature=[0-9a-f]{64}$'
    $match = [regex]::Match($signedUri.Substring($expectedBase.Length), $queryPattern)
    if (-not $match.Success -or $match.Groups[1].Value -cne $match.Groups[2].Value.Substring(0, 8)) {
        throw 'Unexpected SigV4 scope or expiration.'
    }
    Write-Host 'R2 WORKER GRANT EXACT R2 URI / SIGV4 SCOPE OK'

    $phase = 'GRANT EXPIRY UTC CONSISTENCY'
    $stamp = [DateTimeOffset]::ParseExact($match.Groups[2].Value, "yyyyMMdd'T'HHmmss'Z'",
        [Globalization.CultureInfo]::InvariantCulture, [Globalization.DateTimeStyles]::AssumeUniversal)
    $expiry = if ($grant.expiresAt -is [DateTime] -or $grant.expiresAt -is [DateTimeOffset]) {
        [DateTimeOffset]$grant.expiresAt
    } elseif ($grant.expiresAt -is [string]) {
        [DateTimeOffset]::Parse($grant.expiresAt, [Globalization.CultureInfo]::InvariantCulture,
            [Globalization.DateTimeStyles]::AssumeUniversal)
    } else {
        throw 'Invalid grant expiry type.'
    }
    if ($expiry -ne $stamp.AddSeconds(300)) { throw 'Inconsistent grant expiry.' }
    $uri = $match = $reply = $grant = $null
    Write-Host 'R2 WORKER EXACT APPROVED GRANT OK: OccN=370; HTTP 200; TTL=300'

    $phase = 'TAMPERED GRANT'
    $last = $signedUri.Substring($signedUri.Length - 1)
    $tamperedUri = $signedUri.Substring(0, $signedUri.Length - 1) + $(if ($last -ceq '0') { '1' } else { '0' })
    $status = Get-GetStatus $client $tamperedUri
    if ($status -notin @(400, 401, 403)) { throw 'Tampered R2 grant not explicitly refused.' }
    $tamperedUri = $null
    Write-Host "R2 WORKER TAMPERED GRANT REJECTED: HTTP $status"

    $phase = 'AUTHORIZED GET'
    $cts = [System.Threading.CancellationTokenSource]::new([TimeSpan]::FromSeconds(300))
    $response = $client.GetAsync([Uri]$signedUri,
        [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead, $cts.Token).GetAwaiter().GetResult()
    $status = [int]$response.StatusCode
    if ($status -ne 200) {
        Write-Host "R2 WORKER UNEXPECTED GET STATUS: HTTP $status"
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
    Write-Host "R2 WORKER DIRECT GET VERIFIED: HTTP 200; bytes=$actualSize; SHA256=$actualHash"

    $phase = 'EXPIRED GRANT'
    # Wait from receipt of this same URL, not the client wall clock.
    $wait = [int][Math]::Max(0, [Math]::Ceiling(310 - $clock.Elapsed.TotalSeconds))
    Write-Host "Waiting $wait seconds for the exact Worker grant to expire..."
    if ($wait -gt 0) { Start-Sleep -Seconds $wait }
    $status = Get-GetStatus $client $signedUri
    if ($status -notin @(400, 401, 403)) { throw 'Expired R2 grant not explicitly refused.' }
    $signedUri = $null
    Write-Host "R2 WORKER EXPIRED GRANT REJECTED: HTTP $status"
} catch {
    # The original error can contain a bearer URL; never emit it.
    throw "R2 WORKER LIVE TEST FAILED at $phase. No signed URL or raw diagnostic printed."
} finally {
    $token = $wrongToken = $reply = $grant = $signedUri = $tamperedUri = $uri = $match = $null
    if ($null -ne $output) { $output.Dispose() }
    if ($null -ne $stream) { $stream.Dispose() }
    if ($null -ne $response) { $response.Dispose() }
    if ($null -ne $cts) { $cts.Dispose() }
    if ($null -ne $client) { $client.Dispose() }
    elseif ($null -ne $handler) { $handler.Dispose() }
}

# Gradle receives only a non-secret local run ID. The host verifier uses
# the newly downloaded ZIP, never the local archive used for the upload.
Write-Host "R2 WORKER DOWNLOADED ZIP: $archive"
Push-Location $platform
try {
    & $gradle ':shared:testAndroidHostTest' "-PsandboxDownloadedRunId=$runId" '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw 'Downloaded archive host verification failed. Retained file was not deleted.' }
} finally { Pop-Location }
Write-Host 'R2 WORKER LIVE GRANT / DOWNLOAD / HOST INSTALL TEST COMPLETE' -ForegroundColor Green
