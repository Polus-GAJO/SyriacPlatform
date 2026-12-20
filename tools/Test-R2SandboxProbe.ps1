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

. (Join-Path $PSScriptRoot 'R2SandboxSigV4.ps1')
Assert-R2SandboxSigV4SelfTest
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
