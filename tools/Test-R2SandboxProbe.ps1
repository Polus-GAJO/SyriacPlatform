#Requires -Version 5.1
<#
.SYNOPSIS
    Read-only, synthetic MO.6.3B R2 probe. Not a production grant signer.
.DESCRIPTION
    The only target is syriacplatform-sandbox/r2-probe.txt.
    Credentials are prompted locally, never accepted as command arguments.
    Signed URLs, HTTP bodies and raw transport exceptions are not printed.
    No upload, object deletion, file write, public access or DNS change.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $Endpoint,
    [switch] $SelfTestOnly
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Get-Sha256Hex {
    param([byte[]] $Bytes)
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try {
        return [BitConverter]::ToString($sha.ComputeHash($Bytes)).Replace('-', '').ToLowerInvariant()
    } finally { $sha.Dispose() }
}

function Get-HmacSha256 {
    param([byte[]] $Key, [string] $Message)
    $hmac = [System.Security.Cryptography.HMACSHA256]::new($Key)
    try {
        return ,($hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes($Message)))
    } finally { $hmac.Dispose() }
}

function New-SignedGetUri {
    param(
        [string] $HostName, [string] $Path, [string] $Region,
        [string] $AccessKey, [string] $SecretKey,
        [DateTime] $Timestamp, [int] $Expires
    )
    # The two callers use fixed, URI-safe object paths. Not a general path encoder.
    $utc = $Timestamp.ToUniversalTime()
    $culture = [Globalization.CultureInfo]::InvariantCulture
    $stamp = $utc.ToString("yyyyMMdd'T'HHmmss'Z'", $culture)
    $day = $utc.ToString('yyyyMMdd', $culture)
    $scope = "$day/$Region/s3/aws4_request"
    $credential = [Uri]::EscapeDataString("$AccessKey/$scope")
    $seconds = $Expires.ToString($culture)
    $query = "X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=$credential&X-Amz-Date=$stamp&X-Amz-Expires=$seconds&X-Amz-SignedHeaders=host"
    $canonical = "GET`n$Path`n$query`nhost:${HostName}`n`nhost`nUNSIGNED-PAYLOAD"
    $digest = Get-Sha256Hex ([Text.Encoding]::UTF8.GetBytes($canonical))
    $toSign = "AWS4-HMAC-SHA256`n$stamp`n$scope`n$digest"
    $prefix = $dateKey = $regionKey = $serviceKey = $signingKey = $signatureBytes = $null
    try {
        $prefix = [Text.Encoding]::UTF8.GetBytes("AWS4$SecretKey")
        $dateKey = Get-HmacSha256 $prefix $day
        $regionKey = Get-HmacSha256 $dateKey $Region
        $serviceKey = Get-HmacSha256 $regionKey 's3'
        $signingKey = Get-HmacSha256 $serviceKey 'aws4_request'
        $signatureBytes = Get-HmacSha256 $signingKey $toSign
        $signature = [BitConverter]::ToString($signatureBytes).Replace('-', '').ToLowerInvariant()
        return ("https://{0}{1}?{2}&X-Amz-Signature={3}" -f $HostName, $Path, $query, $signature)
    } finally {
        foreach ($keyBytes in @($prefix, $dateKey, $regionKey, $serviceKey, $signingKey, $signatureBytes)) {
            if ($null -ne $keyBytes) { [Array]::Clear($keyBytes, 0, $keyBytes.Length) }
        }
    }
}

# AWS public documentation vector -- example-only credentials, no network call.
# https://docs.aws.amazon.com/AmazonS3/latest/developerguide/sigv4-query-string-auth.html
$vectorTime = [DateTime]::new(2013, 5, 24, 0, 0, 0, [DateTimeKind]::Utc)
$vectorUri = New-SignedGetUri 'examplebucket.s3.amazonaws.com' '/test.txt' 'us-east-1' `
    'AKIAIOSFODNN7EXAMPLE' 'wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY' $vectorTime 86400
$expectedSignature = 'aeeed9bbccd4d02ee5c0109b86d86835f995330da4c265957d157751f604d404'
if (-not $vectorUri.EndsWith("&X-Amz-Signature=$expectedSignature", [StringComparison]::Ordinal)) {
    throw 'R2 SIGV4 SELF TEST FAILED (no R2 request made).'
}
Write-Host 'R2 SIGV4 SELF TEST OK'
if ($SelfTestOnly) { return }

if ($Endpoint -cnotmatch '^https://[a-f0-9]{32}\.r2\.cloudflarestorage\.com/?$') {
    throw 'Use the account S3 API endpoint only (HTTPS, no bucket path or query).'
}
$hostName = ([Uri] $Endpoint).Host
$path = '/syriacplatform-sandbox/r2-probe.txt'
$expectedHash = '8c82011264c6bb4dcc5fc46416893e3600edc9fc7b89ce089b473781055269b0'
$expectedLength = 30
$ttlSeconds = 60

Add-Type -AssemblyName System.Net.Http
# Never follow redirects or request any other target. Bound response body to 31 bytes.
function Invoke-ProbeGet {
    param([System.Net.Http.HttpClient] $Client, [string] $RequestUri, [switch] $VerifyBody)
    $response = $stream = $cts = $null
    try {
        $cts = [System.Threading.CancellationTokenSource]::new([TimeSpan]::FromSeconds(20))
        $response = $Client.GetAsync(
            [Uri] $RequestUri, [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead,
            $cts.Token
        ).GetAwaiter().GetResult()
        $status = [int] $response.StatusCode
        if ($VerifyBody -and $status -eq 200) {
            $declared = $response.Content.Headers.ContentLength
            if ($null -ne $declared -and $declared -ne $expectedLength) {
                throw 'Unexpected response length.'
            }
            $stream = $response.Content.ReadAsStreamAsync().GetAwaiter().GetResult()
            $buffer = [byte[]]::new($expectedLength + 1)
            $read = 0
            while ($read -lt $buffer.Length) {
                $n = $stream.ReadAsync($buffer, $read, $buffer.Length - $read, $cts.Token).GetAwaiter().GetResult()
                if ($n -eq 0) { break }
                $read += $n
            }
            if ($read -ne $expectedLength) { throw 'Unexpected body length.' }
            $bytes = [byte[]]::new($read)
            [Array]::Copy($buffer, $bytes, $read)
            if ((Get-Sha256Hex $bytes) -cne $expectedHash) { throw 'Unexpected SHA256.' }
        }
        return $status
    } finally {
        if ($null -ne $stream) { $stream.Dispose() }
        if ($null -ne $response) { $response.Dispose() }
        if ($null -ne $cts) { $cts.Dispose() }
    }
}

$phase = 'SETUP'
$handler = $client = $accessSecure = $secretSecure = $access = $secret = $signedUri = $tamperedUri = $null
try {
    $handler = [System.Net.Http.HttpClientHandler]::new()
    $handler.AllowAutoRedirect = $false
    $handler.UseCookies = $false
    $client = [System.Net.Http.HttpClient]::new($handler)
    $client.Timeout = [TimeSpan]::FromSeconds(20)

    $phase = 'UNSIGNED GET'
    $status = Invoke-ProbeGet $client "https://$hostName$path"
    if ($status -notin @(400, 401, 403)) {
        Write-Host "R2 UNEXPECTED UNSIGNED STATUS: HTTP $status"
        throw 'Unsigned GET not explicitly rejected.'
    }
    Write-Host "R2 UNSIGNED REJECTED: HTTP $status"

    $phase = 'LOCAL CREDENTIAL INPUT'
    $accessSecure = Read-Host 'R2 Access Key ID (hidden)' -AsSecureString
    $secretSecure = Read-Host 'R2 Secret Access Key (hidden)' -AsSecureString
    $access = [System.Net.NetworkCredential]::new('', $accessSecure).Password.Trim()
    $secret = [System.Net.NetworkCredential]::new('', $secretSecure).Password.Trim()
    if ($access -cnotmatch '^[A-Za-z0-9]{32}$' -or $secret -cnotmatch '^[A-Za-z0-9]{64}$') {
        throw 'Unexpected R2 S3 credential format.'
    }

    $phase = 'AUTHORIZED GET'
    $signedUri = New-SignedGetUri $hostName $path 'auto' $access $secret ([DateTime]::UtcNow) $ttlSeconds
    $access = $secret = $null
    $accessSecure.Dispose(); $accessSecure = $null
    $secretSecure.Dispose(); $secretSecure = $null
    $status = Invoke-ProbeGet $client $signedUri -VerifyBody
    if ($status -ne 200) {
        Write-Host "R2 UNEXPECTED AUTHORIZED STATUS: HTTP $status"
        throw 'Authorized GET failed.'
    }
    Write-Host "R2 AUTHORIZED GET OK: HTTP 200; bytes=$expectedLength; SHA256=$expectedHash"

    $phase = 'TAMPERED GRANT'
    $last = $signedUri.Substring($signedUri.Length - 1)
    $changed = if ($last -ceq '0') { '1' } else { '0' }
    $tamperedUri = $signedUri.Substring(0, $signedUri.Length - 1) + $changed
    $status = Invoke-ProbeGet $client $tamperedUri
    if ($status -notin @(400, 401, 403)) {
        Write-Host "R2 UNEXPECTED TAMPERED STATUS: HTTP $status"
        throw 'Tampered grant not explicitly rejected.'
    }
    Write-Host "R2 TAMPERED GRANT REJECTED: HTTP $status"
    $tamperedUri = $null

    $phase = 'EXPIRED GRANT'
    Write-Host 'Waiting 65 seconds to reuse the exact same expired URL...'
    Start-Sleep -Seconds 65
    $status = Invoke-ProbeGet $client $signedUri
    if ($status -notin @(400, 401, 403)) {
        Write-Host "R2 UNEXPECTED EXPIRED STATUS: HTTP $status"
        throw 'Expired grant not explicitly rejected.'
    }
    Write-Host "R2 EXPIRED GRANT REJECTED: HTTP $status"
    Write-Host 'R2 PRIVATE PROBE OK'
} catch {
    # Do not display raw exception text or request URIs containing grant parameters.
    # Exit with a safe error marker rather than emitting the caught exception.
    throw "R2 PRIVATE PROBE FAILED at $phase. No signed URL or raw diagnostic printed."
} finally {
    $access = $secret = $signedUri = $tamperedUri = $null
    if ($null -ne $accessSecure) { $accessSecure.Dispose() }
    if ($null -ne $secretSecure) { $secretSecure.Dispose() }
    if ($null -ne $client) { $client.Dispose() }
    elseif ($null -ne $handler) { $handler.Dispose() }
}
