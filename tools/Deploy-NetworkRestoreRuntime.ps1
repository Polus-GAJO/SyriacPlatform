#Requires -Version 5.1
# Switch only the confirmed, seeded restore Worker to runtime.
# No database creation, reset, R2 write, Play write or legacy Worker change.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$npx=(Get-Command npx.cmd -ErrorAction Stop).Source
$node=(Get-Command node.exe -ErrorAction Stop).Source
$curl=(Get-Command curl.exe -ErrorAction Stop).Source
$account='fd9f2e4fe4c195f9cd5d08340037b5e0'
$subject='105590479189381455548'
$legacyName='syriacplatform-commerce-network-fixture-v2'
$legacyId='445d1ac4-8d31-4160-96bc-540cf79015b6'
$name='syriacplatform-commerce-network-restore-fixture'
$worker='syriac-commerce-network-restore-ledger'
$id='155c7abb-b471-4a74-b1e9-5d9b80135c07'
$url='https://syriac-commerce-network-restore-ledger.poles-gajuo.workers.dev'
$state=Join-Path $env:LOCALAPPDATA 'SyriacPlatform\NetworkCommerceRestore-v4'
$record=Join-Path $state 'd1.json'
$attempt=Join-Path $state 'runtime-attempted'
$temp=Join-Path ([IO.Path]::GetTempPath()) ('syriac-restore-'+[Guid]::NewGuid().ToString('N'))
$null=New-Item -ItemType Directory -Path $temp
$utf8=New-Object Text.UTF8Encoding($false)
$oldAccount=$env:CLOUDFLARE_ACCOUNT_ID
function Invoke-Wrangler([string[]]$command){
    $previous=$ErrorActionPreference
    try {
        $ErrorActionPreference='Continue'
        $stderr=Join-Path $temp 'wrangler.stderr'
        $reply=& $npx --yes wrangler@4 @command 2> $stderr
        $exitCode=$LASTEXITCODE
    } finally {$ErrorActionPreference=$previous}
    if($exitCode -ne 0){throw "Wrangler command failed (exit $exitCode). STOP; do not retry a write blindly."}
    $reply
}
function Get-Dbs {
    $raw=Invoke-Wrangler @('d1','list','--json')
    $parsed=($raw -join [Environment]::NewLine)|ConvertFrom-Json
    foreach($db in $parsed){
        if($null -eq $db -or $db -is [array] -or -not $db.PSObject.Properties['name']){throw 'D1 listing refused.'}
        $db
    }
}
function Get-DbId($db){
    if($null -eq $db -or $db -is [array]){throw 'Expected one D1 record.'}
    $value=if($db.PSObject.Properties['uuid']){$db.uuid} elseif($db.PSObject.Properties['id']){$db.id} else {throw 'D1 ID missing.'}
    if($value -cnotmatch '^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$'){throw 'D1 ID malformed.'}
    return $value
}
function Get-Row([string]$database,[string]$sql){
    $sql=($sql -replace '[\r\n]+',' ').Trim()
    if($sql -cnotmatch '^SELECT ' -or @($sql.ToCharArray()|Where-Object {$_ -eq ';'}).Count -ne 1 -or -not $sql.EndsWith(';')){throw 'Query shape refused.'}
    $raw=Invoke-Wrangler @('d1','execute',$database,'--remote','--json','--command',$sql)
    $parsed=($raw -join [Environment]::NewLine)|ConvertFrom-Json
    $rows=@(foreach($item in $parsed){if($null -eq $item -or $item -is [array] -or -not $item.PSObject.Properties['success'] -or -not $item.PSObject.Properties['results']){throw 'Read response refused.'};$item})
    if($rows.Count -ne 1 -or $rows[0].success -ne $true -or @($rows[0].results).Count -ne 1){throw 'Read response refused.'}
    return $rows[0].results[0]
}
function Probe([string]$path){
    $http=& $curl -sS --max-time 15 -o NUL -w '%{http_code}' -X POST ($url+$path) -H 'Content-Type: application/json' -d '{}'
    if($LASTEXITCODE -ne 0){throw 'Worker HTTPS probe failed.'}
    return [string]$http
}
try {
    $env:CLOUDFLARE_ACCOUNT_ID=$account
    Push-Location $temp
    try {
        # Source-only staging, no content, credentials or author files.
        foreach($path in @('services/occasion-commerce/commerce-sql.mjs',
            'tools/play-commerce-proof/network-library/d1-wire.mjs','tools/play-commerce-proof/network-library/v3-restore-migration-sql.mjs',
            'tools/play-commerce-proof/network-library/restore-seed-wire.mjs','tools/play-commerce-proof/network-library/restore-runtime-wire.mjs',
            'tools/play-commerce-proof/network-library/restore-runtime-worker.mjs',
            'tools/play-commerce-proof/runtime-d1-fixture/wire.mjs','tools/play-commerce-proof/runtime-d1-fixture/google-identity.mjs')){
            $dest=Join-Path $temp $path
            $null=New-Item -ItemType Directory -Path (Split-Path -Parent $dest) -Force
            Copy-Item -LiteralPath (Join-Path $root $path) -Destination $dest
        }
        & $node --input-type=module -e "await import('./tools/play-commerce-proof/network-library/restore-runtime-worker.mjs')"
        if($LASTEXITCODE -ne 0){throw 'Runtime Worker source graph refused.'}
        $dbs=@(Get-Dbs)
        $known=@{
            'syriacplatform-commerce-sandbox'='c6a0aa82-8246-44ea-9c38-30f9dee53a3c'
            'syriacplatform-commerce-live-proof'='2083ca21-04db-4217-829c-f32769724817'
            'syriacplatform-commerce-network-fixture'='7db63f0e-98dc-4bdb-8182-13f99dc377ac'
            'syriacplatform-commerce-network-fixture-v2'=$legacyId
        }
        foreach($n in $known.Keys){
            $m=@($dbs|Where-Object {$_.name -ceq $n})
            if($m.Count -ne 1 -or (Get-DbId $m[0]) -cne $known[$n]){throw 'Unexpected existing test account/DB identity.'}
        }
        $r=Get-Row $legacyName @"
SELECT (SELECT count(*) FROM network_fixture_bridge_identity WHERE singleton=1 AND target_db='$legacyId' AND runtime_subject='$subject') AS identity_ok,
(SELECT count(*) FROM occasion_commerce_v1_sandbox_authority_pin WHERE singleton=1 AND ack_attempted=1 AND length(config_hash)=64) AS pin_ok,
(SELECT count(*) FROM occasion_commerce_v1_sources) AS sources,
(SELECT count(*) FROM occasion_commerce_v1_decisions) AS decisions,
(SELECT count(*) FROM occasion_commerce_v1_sources s JOIN occasion_commerce_v1_decisions d ON s.scope_id=d.scope_id WHERE s.state='ACKNOWLEDGED' AND s.ack_attempts=1 AND d.verdict='CONFIRMED_OWNED' AND d.decision_sequence=1) AS owned;
"@
        if($r.identity_ok -ne 1 -or $r.pin_ok -ne 1 -or $r.sources -ne 1 -or $r.decisions -ne 1 -or $r.owned -ne 1){throw 'Original source shape changed. No deployment.'}
        $target=@($dbs|Where-Object {$_.name -ceq $name})
        if($target.Count -ne 1 -or (Get-DbId $target[0]) -cne $id -or -not (Test-Path -LiteralPath $record -PathType Leaf)){
            throw 'Exact retained restore D1 not confirmed.'
        }
        $saved=Get-Content -LiteralPath $record -Raw|ConvertFrom-Json
        if($saved.databaseId -cne $id -or $saved.accountId -cne $account -or $saved.databaseName -cne $name -or
            (Test-Path -LiteralPath $attempt)){throw 'Retained seed target changed or runtime deployment already attempted.'}
        # Only aggregate counts, no token, source HMAC, scope HMAC or private keys.
        $migration=Get-Row $name @"
SELECT (SELECT count(*) FROM network_fixture_bridge_identity WHERE singleton=1 AND target_db='$id' AND runtime_subject='$subject') AS identity_ok,
(SELECT count(*) FROM occasion_commerce_v1_mode WHERE singleton=1 AND mode='RESTORED') AS mode_ok,
(SELECT count(*) FROM occasion_commerce_v3_test_migration WHERE singleton=1 AND admitted=1) AS marker_ok,
(SELECT count(*) FROM occasion_commerce_v1_sources) AS sources,
(SELECT count(*) FROM occasion_commerce_v1_decisions) AS decisions,
(SELECT count(*) FROM occasion_commerce_restore_v1_origins) AS origins,
(SELECT count(*) FROM occasion_commerce_v1_sources s JOIN occasion_commerce_v1_decisions d ON s.scope_id=d.scope_id JOIN occasion_commerce_restore_v1_origins o ON o.source_id=s.source_id AND o.scope_id=s.scope_id WHERE s.state='ACKNOWLEDGED' AND s.ack_attempts=1 AND d.verdict='CONFIRMED_OWNED' AND d.decision_sequence=1 AND length(o.installation_fingerprint)=71) AS owned,
(SELECT count(*) FROM occasion_commerce_restore_v1_entitled_bindings) AS entitled,
(SELECT count(*) FROM occasion_commerce_restore_v1_bindings) AS diagnostic,
(SELECT count(*) FROM occasion_commerce_restore_v1_challenges) AS challenges;
"@
        if($migration.identity_ok -ne 1 -or $migration.mode_ok -ne 1 -or $migration.marker_ok -ne 1 -or
            $migration.sources -ne 1 -or $migration.decisions -ne 1 -or $migration.origins -ne 1 -or $migration.owned -ne 1 -or
            $migration.entitled -ne 0 -or $migration.diagnostic -ne 0 -or $migration.challenges -ne 0){
            throw 'Exact completed migration not confirmed. No runtime deployment.'
        }
        if((Probe '/batch') -cne '401' -or (Probe '/restore') -cne '400'){throw 'Seed Worker phase not confirmed.'}
        Write-Host 'ONE MIGRATED ACKNOWLEDGED SOURCE / ORIGINAL SOURCE RETAINED / NO NEW ASSOCIATIONS'
        Write-Host 'Switch only the existing restore Worker; remove the legacy binding. No Play write.'
        if((Read-Host 'Type DEPLOY RESTORE RUNTIME to continue') -cne 'DEPLOY RESTORE RUNTIME'){throw 'Cancelled.'}
        $null=New-Item -ItemType Directory -Path $attempt
        $bindings=@(@{binding='RESTORE_DB';database_name=$name;database_id=$id})
        $config=@{name=$worker;main='tools/play-commerce-proof/network-library/restore-runtime-worker.mjs';compatibility_date='2026-12-22'
            workers_dev=$true;preview_urls=$false;observability=@{enabled=$false};vars=@{RUNTIME_SUBJECT=$subject;TARGET_DB=$id};d1_databases=$bindings}
        [IO.File]::WriteAllText((Join-Path $temp 'wrangler.json'),($config|ConvertTo-Json -Depth 8),$utf8)
        $out=Invoke-Wrangler @('deploy','--config','wrangler.json')
        Write-Host ($out -join [Environment]::NewLine)
        if(($out -join [Environment]::NewLine) -cnotmatch 'https://syriac-commerce-network-restore-ledger\.poles-gajuo\.workers\.dev(?=\s|$)'){throw 'Worker deployment uncertain.'}
        $ok=$false
        for($i=0;$i -lt 8;$i++){
            if((Probe '/restore') -ceq '401' -and (Probe '/batch') -ceq '400'){$ok=$true;break}
            Start-Sleep -Seconds 3
        }
        if(-not $ok){throw 'Worker phase not confirmed. Do not redeploy blindly.'}
        Write-Host "RESTORE RUNTIME WORKER READY / ANONYMOUS HTTP 401 / SEED HTTP 400 / LEGACY BINDING REMOVED"
        Write-Host "D1_DATABASE_ID=$id"
        Write-Host 'NO PLAY WRITE / NO REAL ENTITLEMENT / OLD D1 RETAINED'
        Write-Host 'STOP: wait for runtime Cloud Run deployment before changing phone data.'
    } finally {Pop-Location}
} finally {
    $env:CLOUDFLARE_ACCOUNT_ID=$oldAccount
    Remove-Item -LiteralPath $temp -Recurse -Force
}

