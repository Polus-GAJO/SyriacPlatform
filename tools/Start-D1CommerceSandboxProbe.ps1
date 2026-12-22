#Requires -Version 5.1
# Only starts a local, loopback dev Worker with a dedicated remote D1 binding.
# No deploy, no R2, no store credentials. Config and copies remain outside Git.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$')]
    [string]$DatabaseId
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$databaseName = 'syriacplatform-commerce-sandbox'
$npx = (Get-Command npx.cmd -ErrorAction Stop).Source
$temp = Join-Path ([System.IO.Path]::GetTempPath()) ('syriac-commerce-d1-' + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $temp
try {
    $source = Join-Path $PSScriptRoot 'play-commerce-proof'
    foreach ($file in @('remote-d1-sandbox-probe.mjs','simulated-d1-fixture-ledger.mjs')) {
        Copy-Item -LiteralPath (Join-Path $source $file) -Destination $temp
    }
    Push-Location -LiteralPath $temp
    try {
        # Confirm the exact UUID and dedicated sandbox name via live Wrangler
        # before starting the Worker. Never trust a supplied UUID by itself.
        $raw = & $npx --yes wrangler@4 d1 list --json
        if ($LASTEXITCODE -ne 0) { throw 'D1 list failed. Check Wrangler login/account.' }
        $databases = ($raw -join [Environment]::NewLine) | ConvertFrom-Json
        $matches = @($databases | Where-Object {
            $_.PSObject.Properties['name'] -and $_.name -ceq $databaseName -and
            (($_.PSObject.Properties['uuid'] -and $_.uuid -ieq $DatabaseId) -or
             ($_.PSObject.Properties['id'] -and $_.id -ieq $DatabaseId))
        })
        if ($matches.Count -ne 1) { throw 'Dedicated D1 sandbox name/ID pair not found. STOP.' }

        $config = @{
            name = 'syriac-commerce-d1-local-probe'
            main = 'remote-d1-sandbox-probe.mjs'
            compatibility_date = '2026-12-22'
            workers_dev = $false
            preview_urls = $false
            d1_databases = @(@{
                binding = 'SANDBOX_DB'
                database_name = $databaseName
                database_id = $DatabaseId
                remote = $true
            })
        } | ConvertTo-Json -Depth 8
        [System.IO.File]::WriteAllText((Join-Path $temp 'wrangler.json'), $config,
            (New-Object System.Text.UTF8Encoding($false)))
        Write-Host 'D1 SANDBOX NAME AND ID MATCH'
        Write-Host 'LOCAL LOOPBACK WORKER / REMOTE SYNTHETIC D1 / NOT DEPLOYED'
        Write-Host 'Leave this window open. In another terminal run:'
        Write-Host 'curl.exe -sS -X POST http://127.0.0.1:8791/run'
        & $npx --yes wrangler@4 dev --config wrangler.json --ip 127.0.0.1 --port 8791
        if ($LASTEXITCODE -ne 0) { throw 'Wrangler dev failed (or was interrupted).' }
    } finally {
        Pop-Location
    }
} finally {
    # Remove only the fresh directory generated specifically by this script.
    if (Test-Path -LiteralPath $temp) {
        Remove-Item -LiteralPath $temp -Recurse -Force
    }
}
