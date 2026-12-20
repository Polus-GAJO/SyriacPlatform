# Internal author-only SigV4 helper. Dot-source from the two sandbox test scripts.
# No real credentials, network request or production signer in this file.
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
    # Sandbox callers use fixed URI-safe object paths. Not a general path encoder.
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

function Assert-R2SandboxSigV4SelfTest {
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
}
