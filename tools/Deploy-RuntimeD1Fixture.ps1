#Requires -Version 5.1
# Deploy only the dedicated diagnostic worker. No existing D1 tables changed by deployment.
[CmdletBinding()]
param(
  [Parameter(Mandatory=$true)]
  [ValidatePattern('^[0-9]{15,30}$')]
  [string]$RuntimeSubject
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$databaseName = 'syriacplatform-commerce-live-proof'
$databaseId = '2083ca21-04db-4217-829c-f32769724817'
$npx = (Get-Command npx.cmd -ErrorAction Stop).Source
$curl = (Get-Command curl.exe -ErrorAction Stop).Source
$temp = Join-Path ([System.IO.Path]::GetTempPath()) ('syriac-runtime-proof-' + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $temp
try {
  $source = Join-Path $PSScriptRoot 'play-commerce-proof/runtime-d1-fixture'
  foreach ($name in @('wire.mjs','google-identity.mjs','worker.mjs')) {
    Copy-Item -LiteralPath (Join-Path $source $name) -Destination $temp
  }
  Push-Location -LiteralPath $temp
  try {
    $raw = & $npx --yes wrangler@4 d1 list --json
    if ($LASTEXITCODE -ne 0) { throw 'D1 list failed. Check Wrangler login/account.' }
    $dbs = ($raw -join [Environment]::NewLine) | ConvertFrom-Json
    $matches = @($dbs | Where-Object {
      $_.PSObject.Properties['name'] -and $_.name -ceq $databaseName -and
      (($_.PSObject.Properties['uuid'] -and $_.uuid -ieq $databaseId) -or
       ($_.PSObject.Properties['id'] -and $_.id -ieq $databaseId))
    })
    if ($matches.Count -ne 1) { throw 'Dedicated live proof name/ID pair not found. STOP.' }
    $config = @{
      name = 'syriac-commerce-runtime-proof'
      main = 'worker.mjs'
      compatibility_date = '2026-12-22'
      workers_dev = $true
      preview_urls = $false
      observability = @{ enabled = $false }
      vars = @{ RUNTIME_SUBJECT = $RuntimeSubject; TARGET_DB = $databaseId }
      d1_databases = @(@{
        binding = 'RUNTIME_PROOF_DB'
        database_name = $databaseName
        database_id = $databaseId
      })
    } | ConvertTo-Json -Depth 8
    [System.IO.File]::WriteAllText((Join-Path $temp 'wrangler.json'), $config, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host 'DEDICATED LIVE PROOF D1 NAME AND ID MATCH'
    Write-Host 'Deploy/update only syriac-commerce-runtime-proof; Google-signed requests only.'
    Write-Host 'No purchase, acknowledgement, download, or production entitlement.'
    $raw = & $npx --yes wrangler@4 deploy --config wrangler.json
    $code = $LASTEXITCODE
    $output = $raw -join [Environment]::NewLine
    Write-Host $output
    if ($code -ne 0) { throw 'Worker deployment failed. Inspect the result before retrying.' }
    $urls = @([regex]::Matches($output,'https://syriac-commerce-runtime-proof\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.workers\.dev(?=\s|$)') |
      ForEach-Object { $_.Value } | Select-Object -Unique)
    if ($urls.Count -ne 1) { throw 'Worker deploy completed but URL not identified. Do not redeploy; inspect output.' }
    $endpoint = $urls[0] + '/observe'
    $http = & $curl -sS --max-time 30 -o NUL -w '%{http_code}' -X POST $endpoint -H 'Content-Type: application/json' -d '{}'
    if ($LASTEXITCODE -ne 0 -or $http -ne '401') { throw "STOP: anonymous Worker probe returned HTTP $http (expected 401)." }
    Write-Host 'ANONYMOUS WORKER HTTP 401'
    Write-Host "WORKER_ENDPOINT=$endpoint"
  } finally { Pop-Location }
} finally {
  if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp -Recurse -Force }
}
