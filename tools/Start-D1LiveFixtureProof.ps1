#Requires -Version 5.1
# Loopback local Worker, remote dedicated diagnostic D1 only. Never deploy.
[CmdletBinding()]
param(
  [Parameter(Mandatory=$true)]
  [ValidatePattern('^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$')]
  [string]$DatabaseId,
  [Parameter(Mandatory=$true)]
  [ValidatePattern('^3059301306072a8648ce3d020106082a8648ce3d03010703420004[a-f0-9]{128}$')]
  [string]$IssuerSpki
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$databaseName = 'syriacplatform-commerce-live-proof'
$DatabaseId = $DatabaseId.ToLowerInvariant()
$npx = (Get-Command npx.cmd -ErrorAction Stop).Source
$temp = Join-Path ([System.IO.Path]::GetTempPath()) ('syriac-commerce-live-proof-' + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $temp
try {
  $source = Join-Path $PSScriptRoot 'play-commerce-proof'
  foreach ($name in @('d1-live-fixture-worker.mjs','d1-live-fixture-evidence.mjs')) {
    Copy-Item -LiteralPath (Join-Path $source $name) -Destination $temp
  }
  Push-Location -LiteralPath $temp
  try {
    $raw = & $npx --yes wrangler@4 d1 list --json
    if ($LASTEXITCODE -ne 0) { throw 'D1 list failed. Check Wrangler login/account.' }
    $dbs = ($raw -join [Environment]::NewLine) | ConvertFrom-Json
    $matches = @($dbs | Where-Object {
      $_.PSObject.Properties['name'] -and $_.name -ceq $databaseName -and
      (($_.PSObject.Properties['uuid'] -and $_.uuid -ieq $DatabaseId) -or
       ($_.PSObject.Properties['id'] -and $_.id -ieq $DatabaseId))
    })
    if ($matches.Count -ne 1) { throw 'Dedicated live proof name/ID pair not found. STOP.' }
    $config = @{
      name = 'syriac-commerce-live-proof-local'
      main = 'd1-live-fixture-worker.mjs'
      compatibility_date = '2026-12-22'
      workers_dev = $false
      preview_urls = $false
      vars = @{ ISSUER_SPKI = $IssuerSpki; TARGET_DB = $DatabaseId }
      d1_databases = @(@{
        binding = 'LIVE_PROOF_DB'
        database_name = $databaseName
        database_id = $DatabaseId
        remote = $true
      })
    } | ConvertTo-Json -Depth 8
    [System.IO.File]::WriteAllText((Join-Path $temp 'wrangler.json'), $config, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host 'DEDICATED LIVE PROOF D1 NAME AND ID MATCH'
    Write-Host 'LOOPBACK ONLY / REMOTE LIVE-TEST EVIDENCE D1 / NOT DEPLOYED'
    Write-Host 'In another terminal: curl.exe -sS -X POST http://127.0.0.1:8792/challenge'
    & $npx --yes wrangler@4 dev --config wrangler.json --ip 127.0.0.1 --port 8792
    if ($LASTEXITCODE -ne 0) { throw 'Wrangler dev failed (or was interrupted).' }
  } finally { Pop-Location }
} finally {
  if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp -Recurse -Force }
}
