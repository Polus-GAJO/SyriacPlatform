#Requires -Version 5.1
# New test-only Worker; never overwrite existing evidence or production objects.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$dbName='syriacplatform-commerce-live-proof'
$dbId='2083ca21-04db-4217-829c-f32769724817'
$subject='105590479189381455548'
$bucket='syriacplatform-sandbox'
$worker='syriac-commerce-bound-fixture'
$endpoint='https://syriac-commerce-bound-fixture.poles-gajuo.workers.dev/ledger'
$npx=(Get-Command npx.cmd -ErrorAction Stop).Source
$curl=(Get-Command curl.exe -ErrorAction Stop).Source
$src=Join-Path $PSScriptRoot 'play-commerce-proof'
$temp=Join-Path ([IO.Path]::GetTempPath()) ('syriac-bound-fixture-'+[Guid]::NewGuid().ToString('N'))
$null=New-Item -ItemType Directory -Path $temp
try {
    foreach ($dir in @('bound-fixture','runtime-d1-fixture')) {
        $null=New-Item -ItemType Directory -Path (Join-Path $temp $dir)
    }
    foreach ($f in @('ledger-wire.mjs','ledger-worker.mjs','fulfillment-ledger.mjs','artifact.mjs')) {
        Copy-Item -LiteralPath (Join-Path $src "bound-fixture/$f") -Destination (Join-Path $temp 'bound-fixture')
    }
    foreach ($f in @('wire.mjs','google-identity.mjs')) {
        Copy-Item -LiteralPath (Join-Path $src "runtime-d1-fixture/$f") -Destination (Join-Path $temp 'runtime-d1-fixture')
    }
    Push-Location -LiteralPath $temp
    try {
        $raw=& $npx --yes wrangler@4 d1 list --json
        if ($LASTEXITCODE -ne 0) { throw 'D1 list failed.' }
        $dbs=($raw -join [Environment]::NewLine) | ConvertFrom-Json
        $matches=@($dbs | Where-Object {
            $_.PSObject.Properties['name'] -and $_.name -ceq $dbName -and
            (($_.PSObject.Properties['uuid'] -and $_.uuid -ieq $dbId) -or
             ($_.PSObject.Properties['id'] -and $_.id -ieq $dbId))
        })
        if($matches.Count -ne 1){ throw 'Wrong D1 account or database. STOP.' }
        Write-Host 'DEDICATED LIVE PROOF D1 NAME AND ID MATCH'
        Write-Host 'Only the isolated test Worker and fixed synthetic R2 object will be written.'
        if((Read-Host 'Type DEPLOY BOUND TEST to continue') -cne 'DEPLOY BOUND TEST'){ throw 'Cancelled.' }
        $file=Join-Path $temp 'bound-fixture-v1.txt'
        [IO.File]::WriteAllText($file,"SyriacPlatform bound commerce fixture v1`n",(New-Object Text.UTF8Encoding($false)))
        # The key is reserved exclusively for this synthetic test; identical re-upload is safe.
        & $npx --yes wrangler@4 r2 object put "$bucket/commerce/bound-fixture-v1.txt" "--file=$file" --remote --content-type='text/plain'
        if($LASTEXITCODE -ne 0){throw 'R2 fixture upload failed.'}
        $config=@{
          name=$worker; main='bound-fixture/ledger-worker.mjs'; compatibility_date='2026-12-22'
          workers_dev=$true; preview_urls=$false; observability=@{enabled=$false}
          vars=@{RUNTIME_SUBJECT=$subject; TARGET_DB=$dbId}
          d1_databases=@(@{binding='BOUND_DB';database_name=$dbName;database_id=$dbId})
          r2_buckets=@(@{binding='BOUND_R2';bucket_name=$bucket})
        } | ConvertTo-Json -Depth 8
        [IO.File]::WriteAllText((Join-Path $temp 'wrangler.json'),$config,(New-Object Text.UTF8Encoding($false)))
        $output=& $npx --yes wrangler@4 deploy --config wrangler.json
        $code=$LASTEXITCODE
        Write-Host ($output -join [Environment]::NewLine)
        if($code -ne 0){throw 'Worker deployment failed; inspect output.'}
        if(($output -join [Environment]::NewLine) -cnotmatch 'https://syriac-commerce-bound-fixture\.poles-gajuo\.workers\.dev(?=\s|$)'){
            throw 'Unexpected Worker URL. STOP; do not redeploy blindly.'
        }
        $http=& $curl -sS --max-time 30 -o NUL -w '%{http_code}' -X POST $endpoint -H 'Content-Type: application/json' -d '{}'
        if($LASTEXITCODE -ne 0 -or $http -ne '401'){throw "Anonymous Worker response $http, expected 401."}
        Write-Host 'ANONYMOUS BOUND WORKER HTTP 401'
        Write-Host 'BOUND TEST WORKER READY / SYNTHETIC R2 OBJECT ONLY / NO REAL RIGHTS'
    } finally { Pop-Location }
} finally {if(Test-Path -LiteralPath $temp){Remove-Item -LiteralPath $temp -Recurse -Force}}
